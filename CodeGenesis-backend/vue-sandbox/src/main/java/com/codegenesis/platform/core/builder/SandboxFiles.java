package com.codegenesis.platform.core.builder;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardOpenOption.CREATE_NEW;

/** A deliberately small wire format: no archive links, permissions, devices or target paths from Docker. */
final class SandboxFiles {
    static final int MAGIC = 0x43475631; // CGV1
    static final int MAX_FILES = 5000, MAX_FILE = 32 << 20, MAX_TOTAL = 128 << 20, MAX_LOCK = 8 << 20;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> SKIP = Set.of("node_modules", "dist", ".git", ".svn", ".vscode", ".idea",
            ".npm", ".yarn", ".npmrc", ".yarnrc", ".yarnrc.yml", ".pnpmfile.cjs", ".netrc", ".cache", ".vite",
            ".ssh", ".aws", ".credentials", ".ds_store", "coverage", "id_rsa", "id_ed25519");
    private static final Pattern PRIVATE = Pattern.compile("(?i)\\.env.*|.*\\.(?:pem|key|p12|pfx|jks|keystore|credentials|log)");
    private static final Pattern RESERVED = Pattern.compile("(?i)(?:con|prn|aux|nul|com[0-9]|lpt[0-9])(?:\\..*)?");
    private static final Pattern BAD_CHAR = Pattern.compile("[\\x00-\\x1f\\x7f<>:\"\\\\|?*]");
    record Source(Path file, String name, int size) {}

    static final class Invalid extends IOException {}

    private static boolean privateName(String name) {
        return SKIP.contains(name.toLowerCase(Locale.ROOT)) || PRIVATE.matcher(name).matches();
    }

    private static void validate(String name) throws Invalid {
        String[] parts = name.split("/", -1);
        if (parts.length > 32 || name.getBytes(UTF_8).length > 1024) throw new Invalid();
        for (String part : parts) {
            if (part.isBlank() || part.getBytes(UTF_8).length > 255 || part.endsWith(".") || part.endsWith(" ") || BAD_CHAR.matcher(part).find()
                    || RESERVED.matcher(part).matches()) throw new Invalid();
        }
    }

    /** Freeze the list before starting the container or creating any output. Never walk dependencies. */
    static List<Source> sources(Path root) throws IOException {
        if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new Invalid();
        Path real = root.toRealPath();
        var files = new ArrayList<Source>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            long total;
            int dirs;
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (attrs.isOther() || attrs.isSymbolicLink() || !dir.toRealPath().startsWith(real)) throw new Invalid();
                if (!dir.equals(root) && privateName(dir.getFileName().toString())) return FileVisitResult.SKIP_SUBTREE;
                if (++dirs > MAX_FILES || root.relativize(dir).getNameCount() > 32) throw new Invalid();
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isRegularFile() || attrs.isOther() || attrs.isSymbolicLink()) throw new Invalid();
                if (privateName(file.getFileName().toString())) return FileVisitResult.CONTINUE;
                if (files.size() >= MAX_FILES || attrs.size() > MAX_FILE || (total += attrs.size()) > MAX_TOTAL) {
                    throw new Invalid();
                }
                String name = root.relativize(file).toString().replace(File.separatorChar, '/');
                validate(name);
                files.add(new Source(file, name, (int) attrs.size()));
                return FileVisitResult.CONTINUE;
            }
        });
        return files;
    }

    static void send(List<Source> files, OutputStream pipe) throws IOException {
        try (var out = new DataOutputStream(new BufferedOutputStream(pipe))) {
            out.writeInt(MAGIC);
            byte[] buffer = new byte[65536];
            for (var file : files) {
                byte[] name = file.name().getBytes(UTF_8);
                out.writeInt(name.length);
                out.write(name);
                out.writeInt(file.size());
                try (var in = Files.newInputStream(file.file(), NOFOLLOW_LINKS)) {
                    transfer(in, out, file.size(), buffer);
                    if (in.read() != -1) throw new Invalid();
                }
            }
            out.writeInt(0);
        }
    }

    private static void transfer(InputStream in, OutputStream out, int remaining, byte[] buffer) throws IOException {
        while (remaining > 0) {
            int n = in.read(buffer, 0, Math.min(buffer.length, remaining));
            if (n == -1) throw new EOFException();
            out.write(buffer, 0, n);
            remaining -= n;
        }
    }

    /** Treat all bytes from the build as untrusted, even with a trusted runner image. */
    static void receive(InputStream pipe, Path staging) throws IOException {
        var in = new DataInputStream(new BufferedInputStream(pipe));
        if (in.readInt() != MAGIC) throw new Invalid();
        var seen = new HashSet<String>();
        var directories = new HashSet<Path>();
        byte[] buffer = new byte[65536];
        long total = 0;
        for (;;) {
            int n = in.readInt();
            if (n == 0) break;
            if (n < 0 || n > 1024 || seen.size() > MAX_FILES) throw new Invalid();
            byte[] bytes = new byte[n];
            in.readFully(bytes);
            String name = UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            validate(name);
            boolean lock = seen.isEmpty();
            if (lock ? !name.equals("package-lock.json") : !name.startsWith("dist/")) throw new Invalid();
            if (!seen.add(name.toLowerCase(Locale.ROOT))) throw new Invalid();
            if (!lock) {
                for (String part : name.substring(5).split("/")) if (privateName(part)) throw new Invalid();
            }
            int size = in.readInt();
            if (size < 0 || size > (lock ? MAX_LOCK : MAX_FILE) || (!lock && (total += size) > MAX_TOTAL)) {
                throw new Invalid();
            }
            Path file = staging.resolve(name).normalize();
            if (!file.startsWith(staging)) throw new Invalid();
            // Never re-create a cancelled staging root or traverse an existing link.
            if (!Files.isDirectory(staging, NOFOLLOW_LINKS)) throw new Invalid();
            if (!lock) {
                Path dir = staging;
                for (Path part : staging.relativize(file.getParent())) {
                    dir = dir.resolve(part);
                    if (directories.add(dir)) {
                        if (directories.size() > MAX_FILES) throw new Invalid();
                        Files.createDirectory(dir);
                    } else if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) {
                        throw new Invalid();
                    }
                }
            }
            try (var out = Files.newOutputStream(file, CREATE_NEW, NOFOLLOW_LINKS)) {
                transfer(in, out, size, buffer);
            }
            if (lock) {
                var data = JSON.readTree(file.toFile());
                if (data == null || data.path("lockfileVersion").asInt() != 3 || !data.path("packages").isObject()) {
                    throw new Invalid();
                }
            }
        }
        Path index = staging.resolve("dist/index.html");
        if (in.read() != -1 || !Files.isRegularFile(index, NOFOLLOW_LINKS) || Files.size(index) == 0) throw new Invalid();
    }

    /** Legacy callers may already have a dist. Do not replace it until a complete new result exists. */
    static void install(Path project, Path staging) throws IOException {
        Path dist = project.resolve("dist"), lock = project.resolve("package-lock.json");
        Path previous = staging.resolve("previous");
        if (Files.exists(lock, NOFOLLOW_LINKS) && !Files.isRegularFile(lock, NOFOLLOW_LINKS)) throw new Invalid();
        boolean hadDist = Files.exists(dist, NOFOLLOW_LINKS);
        if (hadDist) {
            if (!Files.isDirectory(dist, NOFOLLOW_LINKS)) throw new Invalid();
            Files.move(dist, previous);
        }
        boolean moved = false;
        try {
            Files.move(staging.resolve("dist"), dist);
            moved = true;
            Files.move(staging.resolve("package-lock.json"), lock, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            if (moved) Files.move(dist, staging.resolve("dist"));
            if (hadDist) Files.move(previous, dist);
            throw e;
        }
    }

    private SandboxFiles() {}
}

package com.codegenesis.platform.version;

import com.codegenesis.platform.constant.AppConstant;
import com.codegenesis.platform.core.builder.VueProjectBuilder;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.net.URI;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Only the staging tree is writable. Published snapshots are immutable, including on restore. */
@Component
@Slf4j
public class SnapshotStore {
    public record Entry(long size, String hash) {}
    public record Manifest(int format, String type, SortedMap<String, Entry> source, SortedMap<String, Entry> preview) {}
    public record Snapshot(String key, Path source, Path preview, Manifest manifest) {}

    private static final Set<String> EXCLUDED = Set.of("node_modules", ".git", ".svn", ".idea", ".vscode",
            ".cache", ".vite", ".npmrc", ".yarnrc", ".ds_store", "coverage", ".ssh", ".aws", ".credentials");
    private static final Pattern ASSET = Pattern.compile(
            "(?i)<(?:script\\b[^>]*?\\bsrc|link\\b(?=[^>]*\\brel\\s*=\\s*['\"](?:stylesheet|modulepreload)['\"])[^>]*?\\bhref)\\s*=\\s*['\"]([^'\"]+)['\"]");
    private final Path root;
    private final VueProjectBuilder builder;
    private final ObjectMapper json = new ObjectMapper();

    public SnapshotStore(@Value("${code.version-root:.version-store}") String directory, VueProjectBuilder builder) {
        root = Path.of(directory).toAbsolutePath().normalize();
        for (String published : List.of(AppConstant.CODE_OUTPUT_ROOT_DIR, AppConstant.CODE_DEPLOY_ROOT_DIR)) {
            Path path = Path.of(published).toAbsolutePath().normalize();
            if (root.startsWith(path) || path.startsWith(root)) throw new IllegalArgumentException("版本目录必须独立于公开目录");
        }
        this.builder = builder;
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Path legacy(String type, long appId) {
        if (!Set.of("html", "multi_file", "vue_project").contains(type)) throw damaged();
        return Path.of(AppConstant.CODE_OUTPUT_ROOT_DIR, type + "_" + appId);
    }

    public Path stage(long appId, long operationId) {
        return root.resolve("staging").resolve(Long.toString(appId)).resolve(Long.toString(operationId));
    }

    public Path snapshots(long appId) {
        return root.resolve("apps").resolve(Long.toString(appId)).resolve("snapshots");
    }

    public Path prepare(long appId, long opId, Path seed) throws IOException {
        Path stage = stage(appId, opId);
        Files.createDirectories(stage.getParent());
        Files.createDirectory(stage);
        Path src = Files.createDirectory(stage.resolve("source"));
        if (seed != null) copyTree(seed, src, true);
        return src;
    }

    public void discard(long appId, long operationId) {
        Path stage = stage(appId, operationId);
        try {
            if (Files.exists(stage, NOFOLLOW_LINKS)) FileSystemUtils.deleteRecursively(stage);
        } catch (IOException ex) {
            log.warn("无法清理操作暂存目录 {}", operationId, ex);
        }
    }

    private static boolean excluded(String name, boolean source) {
        String n = name.toLowerCase(Locale.ROOT);
        return EXCLUDED.contains(n) || n.startsWith(".env") || n.endsWith(".log") || n.endsWith(".pem")
                || n.endsWith(".key") || n.endsWith(".p12") || n.endsWith(".pfx") || n.endsWith(".jks")
                || (source ? n.equals("dist") : n.endsWith(".map"));
    }

    /** Copy regular files and calculate the same ordered inventory used to verify restored versions. */
    static SortedMap<String, Entry> copyTree(Path from, Path dest, boolean source) throws IOException {
        SortedMap<String, Entry> entries = new TreeMap<>();
        if (!Files.isDirectory(from, NOFOLLOW_LINKS)) throw damaged();
        Path realRoot = from.toRealPath();
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            long total;
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (attrs.isOther() || attrs.isSymbolicLink() || !dir.toRealPath().startsWith(realRoot)) throw damaged();
                if (!from.equals(dir) && excluded(dir.getFileName().toString(), source)) return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isRegularFile() || attrs.isOther() || Files.isSymbolicLink(file)) throw damaged();
                if (excluded(file.getFileName().toString(), source)) return FileVisitResult.CONTINUE;
                if (entries.size() >= 5000 || attrs.size() > (32L << 20) || (total += attrs.size()) > (128L << 20)) {
                    throw new BusinessException(ErrorCode.VERSION_LIMIT);
                }
                String name = from.relativize(file).toString().replace(java.io.File.separatorChar, '/');
                if (name.contains("\\") || name.contains(":")) throw damaged();
                byte[] bytes = Files.readAllBytes(file);
                entries.put(name, new Entry(bytes.length, hash(bytes)));
                if (dest != null) {
                    Path out = dest.resolve(name);
                    Files.createDirectories(out.getParent());
                    Files.write(out, bytes, StandardOpenOption.CREATE_NEW);
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return entries;
    }

    Snapshot seal(long appId, long operationId, String type, Consumer<String> recordPending) throws IOException {
        return promote(appId, operationId, checkCandidate(appId, operationId, type), recordPending);
    }

    /** A second build must never pass using dist or text files left by a rejected attempt. */
    void resetCandidate(long appId, long operationId, boolean vue) throws IOException {
        Path work = stage(appId, operationId);
        if (!Files.isDirectory(work, NOFOLLOW_LINKS) || !work.toRealPath().startsWith(root.toRealPath())) throw damaged();
        FileSystemUtils.deleteRecursively(work.resolve("pending"));
        FileSystemUtils.deleteRecursively(work.resolve("build"));
        if (!vue) {
            FileSystemUtils.deleteRecursively(work.resolve("source"));
            Files.createDirectory(work.resolve("source"));
        }
    }

    /** Build and validate a private copy. No permanent snapshot or journal entry exists at this point. */
    Snapshot checkCandidate(long appId, long operationId, String type) throws IOException {
        return checkCandidate(appId, operationId, type, new CompletableFuture<>());
    }

    Snapshot checkCandidate(long appId, long operationId, String type, CompletableFuture<Void> finished) throws IOException {
        Path work = stage(appId, operationId);
        Path input = work.resolve("source");
        Path site = input;
        if (type.equals("vue_project")) {
            Path build = Files.createDirectory(work.resolve("build"));
            copyTree(input, build, true);
            var result = builder.checkProject(build.toString(), finished);
            if (!result.passed()) {
                if (result.repairable()) throw new CandidateRejected(result.message());
                throw new BusinessException(ErrorCode.OPERATION_ERROR, result.message());
            }
            Path lock = build.resolve("package-lock.json");
            if (Files.isRegularFile(lock, NOFOLLOW_LINKS)) Files.copy(lock, input.resolve("package-lock.json"), StandardCopyOption.REPLACE_EXISTING);
            site = build.resolve("dist");
        }
        Path pending = Files.createDirectory(work.resolve("pending"));
        var src = copyTree(input, pending.resolve("source"), true);
        var preview = copyTree(site, pending.resolve("preview"), false);
        if (src.isEmpty() || !preview.containsKey("index.html")) {
            throw new CandidateRejected("缺少入口文件 index.html，请生成完整页面");
        }
        validateSite(pending.resolve("preview"), preview);
        Manifest manifest = new Manifest(1, type, src, preview);
        byte[] bytes = json.writeValueAsBytes(manifest);
        String key = hash(bytes);
        Files.write(pending.resolve("manifest.json"), bytes, StandardOpenOption.CREATE_NEW);
        return new Snapshot(key, pending.resolve("source"), pending.resolve("preview"), manifest);
    }

    Snapshot promote(long appId, long operationId, Snapshot candidate, Consumer<String> recordPending) throws IOException {
        Path pending = stage(appId, operationId).resolve("pending");
        if (!pending.resolve("source").equals(candidate.source())) throw damaged();
        String key = candidate.key();
        Path dest = Files.createDirectories(snapshots(appId)).resolve(key);
        if (!Files.exists(dest, NOFOLLOW_LINKS)) {
            // The journal must be durable before moving a new snapshot out of staging.
            recordPending.accept(key);
            try {
                Files.move(pending, dest, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(pending, dest);
            } catch (FileAlreadyExistsException ignored) {
                // An identical snapshot may survive an interrupted operation.
            }
        }
        return read(appId, key, true);
    }

    /** Called under the app lock for an abandoned, unreferenced snapshot. Remove only after commit. */
    void quarantine(long appId, long operationId, String key) {
        if (key == null || !key.matches("[0-9a-f]{64}")) throw damaged();
        Path original = snapshots(appId).resolve(key);
        if (!Files.exists(original, NOFOLLOW_LINKS)) return;
        try {
            if (!Files.isDirectory(original, NOFOLLOW_LINKS)
                    || !original.toRealPath().startsWith(root.toRealPath())) throw damaged();
            Path quarantine = stage(appId, operationId);
            Files.createDirectories(quarantine);
            if (!quarantine.toRealPath().startsWith(root.toRealPath())) throw damaged();
            Files.move(original, quarantine.resolve("orphan"));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void validateSite(Path preview, Map<String, Entry> files) throws IOException {
        String html = Files.readString(preview.resolve("index.html"));
        if (!Pattern.compile("(?i)<[a-z][a-z0-9-]*[\\s>]").matcher(html).find()) throw new CandidateRejected("未识别到有效的 HTML 标签");
        String lower = html.toLowerCase(Locale.ROOT).strip();
        if (lower.startsWith("```") || lower.endsWith("```")
                || (lower.contains("<html") && !lower.contains("</html>"))
                || (lower.contains("<script") && !lower.contains("</script>"))
                || (lower.contains("<style") && !lower.contains("</style>"))) {
            throw new CandidateRejected("页面内容不完整，请检查 HTML、script 和 style 的闭合标签");
        }
        var assets = ASSET.matcher(html);
        while (assets.find()) {
            String raw = assets.group(1).trim();
            if (raw.isEmpty() || raw.startsWith("//") || raw.startsWith("data:")) continue;
            try {
                URI uri = URI.create(raw);
                if (uri.isAbsolute()) continue;
                String name = uri.normalize().getPath();
                if (name.startsWith("/") || !files.containsKey(name)) {
                    throw new CandidateRejected("入口引用的脚本或样式文件缺失，请检查文件名并使用相对路径");
                }
            } catch (IllegalArgumentException ex) {
                throw new CandidateRejected("入口引用的资源路径无效，请检查链接格式");
            }
        }
    }

    private Path reportPath(long appId, long operationId) {
        return snapshots(appId).resolveSibling("reports").resolve(operationId + ".json");
    }

    // Reports belong to operations, not content hashes. Identical versions can have different reviews.
    void writeReport(long appId, long operationId, GenerationReport report) throws IOException {
        Path temp = stage(appId, operationId).resolve("report.json");
        Files.write(temp, json.writeValueAsBytes(report), StandardOpenOption.CREATE_NEW);
        Path target = reportPath(appId, operationId);
        Files.createDirectories(target.getParent());
        Files.move(temp, target);
    }

    void removeReport(long appId, long operationId) {
        try {
            Files.deleteIfExists(reportPath(appId, operationId));
        } catch (IOException ex) {
            log.warn("无法清理操作报告 {}", operationId);
        }
    }

    GenerationReport readReport(long appId, long operationId) {
        Path path = reportPath(appId, operationId);
        if (Files.notExists(path, NOFOLLOW_LINKS)) return null;
        try {
            if (!Files.isRegularFile(path, NOFOLLOW_LINKS) || Files.size(path) > 64 * 1024
                    || !path.toRealPath().startsWith(root.toRealPath())) throw damaged();
            return json.readValue(Files.readAllBytes(path), GenerationReport.class);
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "运行报告暂时无法读取");
        }
    }

    public Snapshot read(long appId, String key, boolean verify) {
        if (key == null || !key.matches("[0-9a-f]{64}")) throw damaged();
        Path path = snapshots(appId).resolve(key);
        try {
            byte[] bytes = Files.readAllBytes(path.resolve("manifest.json"));
            if (!key.equals(hash(bytes))) throw damaged();
            Manifest m = json.readValue(bytes, Manifest.class);
            Snapshot s = new Snapshot(key, path.resolve("source"), path.resolve("preview"), m);
            if (verify && (!copyTree(s.source(), null, true).equals(m.source())
                    || !copyTree(s.preview(), null, false).equals(m.preview()))) throw damaged();
            return s;
        } catch (IOException ex) {
            throw damaged();
        }
    }

    public static BusinessException damaged() {
        return new BusinessException(ErrorCode.VERSION_DAMAGED);
    }
}

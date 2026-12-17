package com.codegenesis.platform.core.builder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

class SandboxFilesTest {
    private static final byte[] LOCK = "{\"lockfileVersion\":3,\"packages\":{\"\":{}}}".getBytes(UTF_8);
    @TempDir Path root;

    @Test
    void hostCredentialsOldBuildsAndDependenciesAreNotSent() throws Exception {
        for (String name : List.of("node_modules/thing.js", "dist/index.html", ".git/config", ".ssh/secret",
                "src/.env.production", "nested/.npmrc", ".env", ".netrc", "local.PEM", "private.key")) {
            Path file = root.resolve(name);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "private-marker");
        }
        Files.writeString(root.resolve("package.json"), "{}");
        Files.writeString(root.resolve("src/组件.vue"), "<template>中文</template>");
        var sources = SandboxFiles.sources(root);
        assertEquals(List.of("package.json", "src/组件.vue"), sources.stream().map(SandboxFiles.Source::name).sorted().toList());
        var out = new ByteArrayOutputStream();
        SandboxFiles.send(sources, out);
        assertFalse(out.toString(UTF_8).contains("private-marker"));
        assertTrue(out.toString(UTF_8).contains("中文"));
    }

    @Test
    void sourceChangedAfterInventoryAbortsTransfer() throws Exception {
        Files.writeString(root.resolve("package.json"), "{}");
        var sources = SandboxFiles.sources(root);
        Files.writeString(root.resolve("package.json"), "{}\n");
        assertThrows(IOException.class, () -> SandboxFiles.send(sources, new ByteArrayOutputStream()));
    }

    @Test
    void rejectsTraversalPrivatePathsDeviceFilesAndWindowsAliases() throws Exception {
        for (String name : List.of("dist/../other.txt", "dist/./index.html", "dist//index.html",
                "/dist/index.html", "dist/..\\outside", "dist/a:stream", "dist/pkg/CON.txt", "dist/aux",
                "dist/item. ", "dist/.env.private", "dist/.git/config", "source/index.html", "package-lock.json")) {
            assertRejected(output(name));
        }
        assertFalse(Files.exists(root.resolve("other.txt")));
    }

    @Test
    void rejectsDuplicateFilesTrailingBytesAndCorruptHeaders() throws Exception {
        assertRejected(output("dist/index.html"));
        assertRejected(output("dist/INDEX.HTML"));
        byte[] valid = output();
        assertRejected(Arrays.copyOf(valid, valid.length + 1));
        assertRejected(Arrays.copyOf(valid, valid.length - 1));
        valid[0] = 0;
        assertRejected(valid);
        ByteArrayOutputStream bad = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bad)) {
            out.writeInt(SandboxFiles.MAGIC);
            frame(out, "package-lock.json", "{}".getBytes(UTF_8));
            frame(out, "dist/index.html", "ok".getBytes(UTF_8));
            out.writeInt(0);
        }
        assertRejected(bad.toByteArray());
    }

    @Test
    void fileLengthsAreBoundedBeforeAllocation() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(SandboxFiles.MAGIC);
            frame(out, "package-lock.json", LOCK);
            out.writeInt(15);
            out.write("dist/index.html".getBytes(UTF_8));
            out.writeInt(Integer.MAX_VALUE);
        }
        assertThrows(SandboxFiles.Invalid.class,
                () -> SandboxFiles.receive(new ByteArrayInputStream(bytes.toByteArray()), root));
        assertFalse(Files.exists(root.resolve("dist/index.html")));
    }

    @Test
    void aCancelledOrPrepopulatedStageIsNeverRecreatedOrFollowed() throws Exception {
        Path vanished = root.resolve("deleted").resolve("staging");
        assertThrows(IOException.class, () -> SandboxFiles.receive(new ByteArrayInputStream(output()), vanished));
        assertFalse(Files.exists(vanished.getParent()));
        Path dist = Files.createDirectory(root.resolve("dist"));
        assertThrows(IOException.class, () -> SandboxFiles.receive(new ByteArrayInputStream(output()), root));
        assertFalse(Files.exists(dist.resolve("index.html")));
    }

    @Test
    void missingLockOnInstallRestoresExistingDistAndLock() throws Exception {
        Path stage = Files.createTempDirectory(root, "stage");
        var project = Files.createDirectory(root.resolve("project"));
        Files.writeString(Files.createDirectory(project.resolve("dist")).resolve("index.html"), "working");
        Files.writeString(project.resolve("package-lock.json"), "existing");
        Files.writeString(Files.createDirectory(stage.resolve("dist")).resolve("index.html"), "incomplete");
        assertThrows(IOException.class, () -> SandboxFiles.install(project, stage));
        assertEquals("working", Files.readString(project.resolve("dist/index.html")));
        assertEquals("existing", Files.readString(project.resolve("package-lock.json")));
    }

    @Test
    void validResponseIsStagedBeforeReplacingLegacyOutput() throws Exception {
        var stage = Files.createTempDirectory(root, "stage");
        var project = Files.createDirectory(root.resolve("project"));
        Files.writeString(Files.createDirectory(project.resolve("dist")).resolve("old.js"), "previous");
        Files.writeString(project.resolve("keep"), "original");
        SandboxFiles.receive(new ByteArrayInputStream(output("dist/assets/应用.js")), stage);
        assertTrue(Files.exists(project.resolve("dist/old.js")));
        SandboxFiles.install(project, stage);
        assertFalse(Files.exists(project.resolve("dist/old.js")));
        assertEquals("original", Files.readString(project.resolve("keep")));
        assertTrue(Files.isRegularFile(project.resolve("dist/assets/应用.js")));
        assertArrayEquals(LOCK, Files.readAllBytes(project.resolve("package-lock.json")));
    }

    @Test
    void noHostBindOrImplicitPullAndNoUntrustedImageArguments() {
        var args = new DockerSandbox("codegenesis-vue-sandbox:1", Duration.ofSeconds(10)).command("cg-vue-test");
        assertTrue(args.containsAll(List.of("--rm", "--pull=never", "--network=none", "--read-only", "--user=1000:1000",
                "--cap-drop=ALL", "--cgroupns=private", "--security-opt=no-new-privileges", "--log-driver=none", "--pids-limit=128",
                "--memory=1024m", "--memory-swap=1024m", "--cpus=1.5", "--env=HTTP_PROXY=", "--env=https_proxy=")));
        assertFalse(args.stream().anyMatch(s -> s.startsWith("--mount") || s.startsWith("--volume")
                || s.equals("-v") || s.startsWith("--privileged") || s.contains("docker.sock")));
        for (String s : List.of("--privileged", "-v:bad", "image:version --net=host", "unversioned", "")) {
            assertThrows(IllegalArgumentException.class, () -> new VueProjectBuilder(s, 1));
        }
        assertThrows(IllegalArgumentException.class, () -> new VueProjectBuilder("ok:1", 0));
        assertThrows(IllegalArgumentException.class, () -> new VueProjectBuilder("ok:1", 99));
    }

    @Test
    void onlySourceProblemsConsumeAgentRetryBudget() {
        for (int code : new int[]{24, 25, 27, 28, 29, 125, 126, 127, 137, 143}) {
            var result = VueProjectBuilder.failure(code, "private-marker");
            assertFalse(result.passed());
            assertFalse(result.repairable());
            assertFalse(result.message().contains("private-marker"));
        }
        assertTrue(VueProjectBuilder.failure(20, "ENOTCACHED").repairable());
        assertTrue(VueProjectBuilder.failure(21, "parse error").repairable());
        assertFalse(VueProjectBuilder.failure(21, "ENOSPC").repairable());
    }

    private void assertRejected(byte[] bytes) throws IOException {
        Path partial = Files.createTempDirectory(root, "invalid");
        assertThrows(IOException.class, () -> SandboxFiles.receive(new ByteArrayInputStream(bytes), partial));
    }

    private static byte[] output(String... names) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(SandboxFiles.MAGIC);
            frame(out, "package-lock.json", LOCK);
            frame(out, "dist/index.html", "ok".getBytes(UTF_8));
            for (String name : names) frame(out, name, "js".getBytes(UTF_8));
            out.writeInt(0);
        }
        return bytes.toByteArray();
    }

    private static void frame(DataOutputStream out, String name, byte[] data) throws IOException {
        byte[] path = name.getBytes(UTF_8);
        out.writeInt(path.length);
        out.write(path);
        out.writeInt(data.length);
        out.write(data);
    }
}

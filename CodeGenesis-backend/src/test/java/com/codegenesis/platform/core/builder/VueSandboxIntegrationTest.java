package com.codegenesis.platform.core.builder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.codegenesis.platform.core.builder.SandboxContainers.containers;
import static org.junit.jupiter.api.Assertions.*;

/** Real Docker Engine tests. The image is built up front, never pulled by a test or generation. */
@EnabledIfEnvironmentVariable(named = "CODEGENESIS_VUE_SANDBOX_IT", matches = "true")
class VueSandboxIntegrationTest {
    private static final String IMAGE = System.getenv().getOrDefault("CODEGENESIS_VUE_SANDBOX_IMAGE",
            "codegenesis-vue-sandbox:1");
    private static final String PACKAGE = """
            {"name":"sample","version":"1.0.0","private":true,
             "scripts":{"preinstall":"exit 1","install":"exit 1","postinstall":"exit 1",
             "prebuild":"exit 1","build":"node build.mjs","postbuild":"exit 1"}}
            """;
    @TempDir Path temp;

    private Path project(String script) throws IOException {
        Path root = Files.createDirectory(temp.resolve("项目 build 1"));
        Files.writeString(root.resolve("package.json"), PACKAGE);
        Files.writeString(root.resolve("build.mjs"), script);
        Files.writeString(Files.createDirectory(root.resolve("dist")).resolve("index.html"), "previous");
        return root;
    }

    @Test
    void restrictedWorkerCanBuildButOnlyDistAndOriginalLockReturn() throws Exception {
        Path root = project("""
                import fs from 'node:fs'
                import os from 'node:os'
                import assert from 'node:assert/strict'
                assert.equal(process.getuid(), 1000)
                assert.equal(process.getgid(), 1000)
                const status = fs.readFileSync('/proc/self/status','utf8')
                assert.match(status, /CapEff:\\s*0+\\s/)
                assert.match(status, /NoNewPrivs:\\s*1/)
                assert.deepEqual(Object.keys(os.networkInterfaces()), ['lo'])
                const mounts = fs.readFileSync('/proc/self/mounts','utf8')
                assert.match(mounts, /\\s\\/\\s\\S+\\sro,/)
                assert.match(mounts, /\\s\\/job\\stmpfs\\srw,/)
                assert.equal(fs.existsSync('/var/run/docker.sock'), false)
                for (const key of ['MYSQL_PASSWORD','DASHSCOPE_API_KEY','CODEGENESIS_MODEL_MASTER_KEY',
                                     'HTTP_PROXY','HTTPS_PROXY','ALL_PROXY','DOCKER_HOST']) assert.ok(!process.env[key])
                for (const file of ['.npmrc','.env.local','dist','private.pem','../outside.txt'])
                  assert.equal(fs.existsSync(file),false)
                const cgroup = name => fs.readFileSync('/sys/fs/cgroup/'+name, 'utf8').trim()
                if (fs.existsSync('/sys/fs/cgroup/cgroup.controllers')) {
                  assert.equal(cgroup('memory.max'), '1073741824')
                  assert.equal(cgroup('pids.max'), '128')
                  const [quota,period] = cgroup('cpu.max').split(' ').map(Number)
                  assert.equal(quota / period, 1.5)
                }
                fs.writeFileSync('package-lock.json','tampered')
                fs.writeFileSync('package.json','tampered')
                fs.writeFileSync('../outside.txt','container')
                fs.mkdirSync('dist/assets',{recursive:true})
                fs.writeFileSync('dist/assets/图标.txt','done')
                fs.writeFileSync('dist/index.html','<html>isolated</html>')
                console.log('x'.repeat(100000))
                """);
        for (var name : List.of(".npmrc", ".env.local", "private.pem")) Files.writeString(root.resolve(name), "local");
        Files.writeString(temp.resolve("outside.txt"), "outside");
        var result = new VueProjectBuilder(IMAGE, 1).checkProject(root.toString());
        assertTrue(result.passed(), result.message());
        assertEquals("outside", Files.readString(temp.resolve("outside.txt")));
        assertEquals(PACKAGE, Files.readString(root.resolve("package.json")));
        assertTrue(Files.readString(root.resolve("package-lock.json")).contains("lockfileVersion"));
        assertEquals("<html>isolated</html>", Files.readString(root.resolve("dist/index.html")));
        assertEquals("done", Files.readString(root.resolve("dist/assets/图标.txt")));
        assertFalse(Files.exists(root.resolve("node_modules")));
    }

    @Test
    void runnerRejectsRelaxedLimitsBeforeAcceptingAnySource() throws Exception {
        var args = new ArrayList<>(new DockerSandbox(IMAGE, Duration.ofSeconds(15))
                .command("cg-vue-test-" + UUID.randomUUID()));
        args.set(args.indexOf("--cpus=1.5"), "--cpus=2");
        Process worker = new ProcessBuilder(args).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            worker.getOutputStream().close();
            assertTrue(worker.waitFor(20, TimeUnit.SECONDS));
            assertEquals(29, worker.exitValue(), "Isolation check must run before reading the empty input");
        } finally {
            if (worker.isAlive()) worker.destroyForcibly();
        }
    }

    @Test
    void legacyVueTemplateAndItsGeneratedLockRebuildOffline() throws Exception {
        var root = project("");
        Files.writeString(root.resolve("package.json"), """
                {"name":"legacy","version":"1.0.0","type":"module","scripts":{"build":"vite build --base=./"},
                 "dependencies":{"vue":"^3.3.4","vue-router":"^4.2.4"},
                 "devDependencies":{"@vitejs/plugin-vue":"^4.2.3","vite":"^4.4.5"}}
                """);
        Files.writeString(root.resolve("index.html"),
                "<div id='app'></div><script type='module' src='./main.js'></script>");
        Files.writeString(root.resolve("main.js"),
                "import {createApp} from 'vue';import App from './App.vue';createApp(App).mount('#app')");
        Files.writeString(root.resolve("App.vue"), "<template><button>旧项目</button></template>");
        Files.writeString(root.resolve("vite.config.mjs"),
                "import vue from '@vitejs/plugin-vue'; export default { plugins:[vue()] }");
        var builder = new VueProjectBuilder(IMAGE, 1);
        var first = builder.checkProject(root.toString());
        assertTrue(first.passed(), first.message());
        var lock = Files.readString(root.resolve("package-lock.json"));
        var packages = new com.fasterxml.jackson.databind.ObjectMapper().readTree(lock).path("packages");
        assertTrue(packages.path("node_modules/vite").path("version").asText().startsWith("4."));
        assertTrue(Files.readString(root.resolve("dist/index.html")).contains("./assets/"));
        var second = builder.checkProject(root.toString());
        assertTrue(second.passed(), second.message());
        assertEquals(lock, Files.readString(root.resolve("package-lock.json")));
        assertFalse(Files.exists(root.resolve("node_modules")));
    }

    @Test
    void unavailableImageNeverRunsBuildOnHost() throws Exception {
        var root = project("import fs from 'node:fs';fs.writeFileSync('should-not-exist','unreachable')");
        var missing = new VueProjectBuilder("codegenesis-not-installed:" + UUID.randomUUID(), 1);
        var result = missing.checkProject(root.toString());
        assertFalse(result.passed());
        assertFalse(result.repairable());
        assertTrue(result.message().contains("Docker"));
        assertFalse(Files.exists(root.resolve("should-not-exist")));
        assertEquals("previous", Files.readString(root.resolve("dist/index.html")));
        assertFalse(Files.exists(root.resolve("package-lock.json")));
    }

    @Test
    void unsupportedDependencyAndInvalidOutputLeavePreviousBuildIntact() throws Exception {
        Path root = project("""
                import fs from 'node:fs'
                fs.mkdirSync('dist')
                fs.writeFileSync('dist/index.html','bad')
                fs.symlinkSync('index.html','dist/link')
                """);
        var builder = new VueProjectBuilder(IMAGE, 1);
        var link = builder.checkProject(root.toString());
        assertFalse(link.passed());
        assertFalse(link.repairable());
        assertTrue(link.message().contains("dist"), link.message());
        Files.writeString(root.resolve("package.json"), PACKAGE.replace("\"private\":true",
                "\"dependencies\":{\"cg-test-absent-library\":\"1.0.0\"}"));
        var missing = builder.checkProject(root.toString());
        assertTrue(missing.repairable());
        assertTrue(missing.message().contains("离线依赖"), missing.message());
        Files.writeString(root.resolve("package.json"), PACKAGE.replace("\"private\":true",
                "\"devDependencies\":{\"other\":\"file:../local\"}"));
        assertTrue(builder.checkProject(root.toString()).message().contains("npm 仓库"));
        Files.writeString(root.resolve("package.json"), PACKAGE);
        var lock = root.resolve("package-lock.json");
        String nonRegistry = """
                {"lockfileVersion":3,"packages":{"node_modules/a":{"resolved":"file:../local"}}}
                """;
        assertFalse(Files.exists(lock));
        Files.writeString(lock, nonRegistry);
        var invalid = builder.checkProject(root.toString());
        assertFalse(invalid.passed());
        assertTrue(invalid.message().contains("npm 仓库"), invalid.message());
        assertEquals(nonRegistry, Files.readString(lock));
        assertEquals("previous", Files.readString(root.resolve("dist/index.html")));
    }

    @Test
    void cancellingOneOfTwoBuildsKeepsTheOtherProjectIsolatedAndRunning() throws Exception {
        var before = containers();
        var first = project("setInterval(() => {}, 1000)");
        Files.writeString(first.resolve("first-only.txt"), "private to the first job");
        var second = Files.createDirectory(temp.resolve("second"));
        Files.writeString(second.resolve("package.json"), PACKAGE);
        Files.writeString(second.resolve("build.mjs"), """
                import fs from 'node:fs'
                import assert from 'node:assert/strict'
                assert.equal(fs.existsSync('first-only.txt'), false)
                await new Promise(resolve => setTimeout(resolve, 3000))
                fs.mkdirSync('dist')
                fs.writeFileSync('dist/index.html', 'second only')
                """);
        var builder = new VueProjectBuilder(IMAGE, 2);
        var cancelFirst = new CompletableFuture<Void>();
        var cancelSecond = new CompletableFuture<Void>();
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                var a = tasks.submit(() -> builder.checkProject(first.toString(), cancelFirst));
                var b = tasks.submit(() -> builder.checkProject(second.toString(), cancelSecond));
                var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (containers().size() < before.size() + 2 && !b.isDone() && System.nanoTime() < deadline) {
                    Thread.sleep(100);
                }
                assertEquals(before.size() + 2, containers().size());
                cancelFirst.complete(null);
                var stopped = a.get(18, TimeUnit.SECONDS);
                assertFalse(stopped.passed());
                assertTrue(stopped.message().contains("停止"), stopped.message());
                var built = b.get(30, TimeUnit.SECONDS);
                assertTrue(built.passed(), built.message());
            } finally {
                cancelFirst.complete(null);
                cancelSecond.complete(null);
            }
        }
        assertEquals(before, containers());
        assertEquals("previous", Files.readString(first.resolve("dist/index.html")));
        assertFalse(Files.exists(first.resolve("package-lock.json")));
        assertEquals("second only", Files.readString(second.resolve("dist/index.html")));
        assertFalse(Files.exists(second.resolve("first-only.txt")));
    }

    @Test
    void deadlineRemovesWorkerEvenIfScriptDoesNotFinish() throws Exception {
        var before = containers();
        Path root = project("setInterval(() => {}, 1000)");
        var builder = new VueProjectBuilder(new DockerSandbox(IMAGE, Duration.ofSeconds(5)), 1);
        var result = builder.checkProject(root.toString());
        assertTrue(result.message().contains("超时"), result.message());
        assertFalse(result.repairable());
        assertEquals(before, containers());
        assertEquals("previous", Files.readString(root.resolve("dist/index.html")));
    }

    @Test
    void interruptionReleasesSlotAndRemovesOnlyTheCurrentWorker() throws Exception {
        Path root = project("setInterval(() => {}, 1000)");
        var before = containers();
        var builder = new VueProjectBuilder(IMAGE, 1);
        var result = new AtomicReference<VueProjectBuilder.Result>();
        Thread task = Thread.ofPlatform().start(() -> result.set(builder.checkProject(root.toString())));
        try {
            var until = System.nanoTime() + Duration.ofSeconds(15).toNanos();
            while (System.nanoTime() < until && containers().equals(before) && task.isAlive()) Thread.sleep(120);
            assertTrue(task.isAlive());
            assertFalse(containers().equals(before));
            assertTrue(builder.checkProject(root.toString()).message().contains("正忙"));
        } finally {
            task.interrupt();
            task.join(18000);
        }
        assertFalse(task.isAlive());
        assertTrue(result.get().message().contains("中断"), result.get().message());
        assertEquals(before, containers());
        assertFalse(Files.exists(root.resolve("package-lock.json")));
        Files.writeString(root.resolve("build.mjs"),
                "import fs from 'node:fs';fs.mkdirSync('dist');fs.writeFileSync('dist/index.html','done')");
        assertTrue(builder.buildProject(root.toString()));
    }
}

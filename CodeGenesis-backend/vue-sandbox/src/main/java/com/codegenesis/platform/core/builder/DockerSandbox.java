package com.codegenesis.platform.core.builder;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

/** The host launches the Docker CLI only. Neither the CLI nor the daemon gets a project path. */
@Slf4j
final class DockerSandbox {
    private static final Pattern IMAGE = Pattern.compile(
            "[a-z0-9][a-z0-9._:/-]{0,200}(?::[A-Za-z0-9_][A-Za-z0-9._-]{0,127}|@sha256:[0-9a-f]{64})");
    private static final Set<String> CLIENT_ENV = Set.of("PATH", "HOME", "USERPROFILE", "APPDATA", "LOCALAPPDATA",
            "TEMP", "TMP", "SYSTEMROOT", "WINDIR", "SYSTEMDRIVE", "PATHEXT", "LANG", "LC_ALL",
            "DOCKER_CONFIG", "DOCKER_HOST", "DOCKER_CONTEXT", "DOCKER_TLS_VERIFY", "DOCKER_CERT_PATH",
            "XDG_RUNTIME_DIR", "SSH_AUTH_SOCK");
    private final String image;
    private final Duration timeout;

    DockerSandbox(String image, Duration timeout) {
        if (!IMAGE.matcher(image).matches()) throw new IllegalArgumentException("请指定带版本标签或摘要的沙箱镜像");
        this.image = image;
        this.timeout = timeout;
    }

    List<String> command(String name) {
        var args = new ArrayList<>(List.of("docker", "run", "--rm", "--init", "--interactive", "--pull=never",
                "--name=" + name, "--label=org.codegenesis.role=vue-build",
                "--network=none", "--read-only", "--user=1000:1000", "--cap-drop=ALL",
                "--security-opt=no-new-privileges", "--log-driver=none", "--ipc=private", "--cgroupns=private",
                "--memory=1024m", "--memory-swap=1024m", "--cpus=1.5", "--pids-limit=128",
                "--ulimit=nofile=1024:1024", "--ulimit=core=0:0",
                "--tmpfs=/job:rw,exec,nosuid,nodev,size=512m,mode=1777",
                "--tmpfs=/tmp:rw,noexec,nosuid,nodev,size=32m,mode=1777"));
        // Docker client config can inject proxy URLs containing credentials without an explicit -e.
        for (String key : List.of("HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "FTP_PROXY", "NO_PROXY")) {
            args.add("--env=" + key + "=");
            args.add("--env=" + key.toLowerCase(Locale.ROOT) + "=");
        }
        // Independent deadline if the backend exits. No host shell or image-supplied entrypoint.
        args.addAll(List.of("--entrypoint=/usr/bin/timeout", image, "-s", "KILL", "500",
                "/usr/local/bin/node", "/opt/runner.mjs"));
        return List.copyOf(args);
    }

    private static ProcessBuilder docker(List<String> args) {
        var process = new ProcessBuilder(args);
        process.environment().keySet().removeIf(k -> !CLIENT_ENV.contains(k.toUpperCase(Locale.ROOT)));
        return process;
    }

    VueProjectBuilder.Result run(List<SandboxFiles.Source> files, Path staging, CompletableFuture<Void> finishedRun)
            throws IOException, InterruptedException, TimeoutException {
        if (finishedRun.isDone()) throw new CancellationException();
        String name = "cg-vue-" + UUID.randomUUID();
        Process p = docker(command(name)).start();
        boolean finished = false;
        try (var io = Executors.newVirtualThreadPerTaskExecutor()) {
            var sent = io.submit(() -> {
                SandboxFiles.send(files, p.getOutputStream());
                return null;
            });
            var received = io.submit(() -> {
                try (var stream = p.getInputStream()) {
                    SandboxFiles.receive(stream, staging);
                }
                return null;
            });
            var errors = io.submit(() -> diagnostics(p.getErrorStream()));
            try {
                // An SSE error can terminate the outer stream without interrupting this scheduler thread.
                CompletableFuture.anyOf(p.onExit(), finishedRun).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
                if (finishedRun.isDone()) throw new CancellationException();
                int exit = p.exitValue();
                // The runner reserves 20..29 for controlled errors. Do not treat Docker failures as bad code.
                String detail = errors.get(5, TimeUnit.SECONDS);
                if (exit != 0) {
                    finished = exit >= 20 && exit <= 29;
                    return VueProjectBuilder.failure(exit, detail);
                }
                sent.get(5, TimeUnit.SECONDS);
                received.get(5, TimeUnit.SECONDS);
                finished = true;
                return VueProjectBuilder.Result.ok();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof SandboxFiles.Invalid || e.getCause() instanceof java.io.EOFException) {
                    throw new SandboxFiles.Invalid();
                }
                throw new IOException("沙箱文件传输失败", e);
            } finally {
                // Kill the client before waiting for pipe readers. A detached container can outlive docker run.
                if (!finished) {
                    if (p.isAlive()) p.destroyForcibly();
                    remove(name);
                }
            }
        }
    }

    private static String diagnostics(InputStream stream) throws IOException {
        try (stream) {
            byte[] head = stream.readNBytes(16384);
            stream.transferTo(java.io.OutputStream.nullOutputStream());
            return new String(head, UTF_8);
        }
    }

    private static void remove(String name) {
        boolean interrupted = Thread.interrupted();
        try {
            var cleanup = docker(List.of("docker", "rm", "--force", name))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if (!cleanup.waitFor(10, TimeUnit.SECONDS)) log.warn("沙箱清理超时 {}", name);
            } finally {
                if (cleanup.isAlive()) cleanup.destroyForcibly();
            }
        } catch (IOException e) {
            log.warn("无法确认沙箱清理结果 {}", name);
        } catch (InterruptedException e) {
            interrupted = true;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}

package com.codegenesis.platform.core.builder;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Used by the version harness, the legacy workflow and the app microservice. Never run project code locally. */
@Slf4j
@Component
public class VueProjectBuilder {
    private final DockerSandbox sandbox;
    private final Semaphore slots;

    @Autowired
    public VueProjectBuilder(
            @Value("${CODEGENESIS_VUE_SANDBOX_IMAGE:codegenesis-vue-sandbox:1}") String image,
            @Value("${CODEGENESIS_VUE_SANDBOX_PARALLELISM:2}") int parallelism) {
        this(new DockerSandbox(image, Duration.ofSeconds(510)), parallelism);
    }

    VueProjectBuilder(DockerSandbox sandbox, int parallelism) {
        if (parallelism < 1 || parallelism > 8) throw new IllegalArgumentException("沙箱并发数须为 1 至 8");
        this.sandbox = sandbox;
        this.slots = new Semaphore(parallelism);
    }

    private static final Pattern POSITION = Pattern.compile(
            "(?:^|[/\\\\\\s])([\\w.-]{1,64}\\.(?:vue|[cm]?[jt]sx?|css|scss|html))[:(](\\d{1,6})[:,](\\d{1,6})");
    private static final Pattern OUTAGE = Pattern.compile(
            "\\b(?:EAI_AGAIN|ENOTFOUND|EACCES|EPERM|ENOSPC|ECONNRESET|ECONNREFUSED|ETIMEDOUT|E401|E403|E429|E5\\d\\d)\\b");

    public record Result(boolean passed, boolean repairable, String message) {
        static Result ok() { return new Result(true, false, "Vue 项目构建成功"); }
        static Result defect(String detail) { return new Result(false, true, detail); }
        static Result unavailable(String detail) { return new Result(false, false, detail); }
    }

    public void buildProjectAsync(String projectPath) {
        Thread.ofVirtual().name("vue-builder-" + System.currentTimeMillis()).start(() -> {
            if (!buildProject(projectPath)) log.warn("异步 Vue 构建未完成");
        });
    }

    public boolean buildProject(String projectPath) {
        return checkProject(projectPath).passed();
    }

    public Result checkProject(String projectPath) {
        return checkProject(projectPath, new CompletableFuture<>());
    }

    public Result checkProject(String projectPath, CompletableFuture<Void> finished) {
        if (!slots.tryAcquire()) return Result.unavailable("Vue 构建沙箱正忙，请稍后重试");
        Path staging = null;
        try {
            Path project = Path.of(projectPath).toAbsolutePath().normalize();
            if (project.getParent() == null || !Files.isDirectory(project, NOFOLLOW_LINKS)) {
                return Result.unavailable("构建目录不可用");
            }
            if (!Files.isRegularFile(project.resolve("package.json"), NOFOLLOW_LINKS)) {
                return Result.defect("Vue 项目缺少 package.json");
            }
            var files = SandboxFiles.sources(project);
            staging = Files.createTempDirectory(project.getParent(), ".cg-vue-");
            var result = sandbox.run(files, staging, finished);
            if (!result.passed()) return result;
            if (finished.isDone()) throw new CancellationException();
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            SandboxFiles.install(project, staging);
            return Result.ok();
        } catch (CancellationException e) {
            return Result.unavailable("Vue 沙箱构建已停止");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.unavailable("Vue 沙箱构建已中断");
        } catch (TimeoutException e) {
            return Result.unavailable("Vue 沙箱执行超时，工作版本未改变");
        } catch (SandboxFiles.Invalid e) {
            return Result.unavailable("沙箱拒绝了不安全、不完整或超出限制的文件");
        } catch (IOException e) {
            return Result.unavailable("Vue 沙箱不可用，请检查 Docker、构建镜像和临时目录权限");
        } finally {
            try {
                if (staging != null) FileSystemUtils.deleteRecursively(staging);
            } catch (IOException e) {
                log.warn("Vue 沙箱暂存文件未能清理");
            } finally {
                slots.release();
            }
        }
    }

    static Result failure(int exit, String detail) {
        return switch (exit) {
            case 20 -> diagnostic(true, detail);
            case 21 -> diagnostic(false, detail);
            case 22 -> Result.defect("请在 package.json 中提供 build 命令");
            case 23 -> Result.defect("构建未生成 dist/index.html，请检查入口与输出目录");
            case 24 -> Result.unavailable("Vue 沙箱执行超时，工作版本未改变");
            case 25 -> Result.unavailable("沙箱无法读取本次源码，请检查文件和存储");
            case 26 -> Result.defect("请检查 package.json 和锁文件，仅支持 npm 仓库版本依赖及 v2/v3 锁文件");
            case 27, 137 -> Result.unavailable("Vue 沙箱运行中断，请检查内存与进程限制");
            case 28 -> Result.unavailable("沙箱拒绝了 dist 中的链接、特殊文件或超限产物");
            case 29 -> Result.unavailable("Vue 沙箱隔离检查未通过，请核对 Linux 容器、seccomp 和 cgroup v2 限制");
            default -> Result.unavailable("Vue 沙箱启动失败，请确认 Linux Docker 可用且已准备构建镜像");
        };
    }

    static Result diagnostic(boolean install, String output) {
        if (OUTAGE.matcher(output).find()) return Result.unavailable("构建环境或依赖服务不可用，请稍后再试");
        if (install) {
            if (output.contains("ENOTCACHED") || output.contains("ETARGET")) {
                return Result.defect("沙箱缺少离线依赖，请按模板使用已缓存版本，或联系管理员更新镜像");
            }
            if (output.contains("EJSONPARSE") || output.contains("ERESOLVE")
                    || output.contains("E404")) return Result.defect("请检查 package.json 格式、依赖名和版本兼容性");
            return Result.unavailable("离线依赖安装失败，请检查沙箱镜像和依赖清单");
        }
        if (output.contains("Missing script")) return Result.defect("请在 package.json 中提供 build 命令");
        String location = "";
        var match = POSITION.matcher(output);
        if (match.find()) location = "（" + match.group(1) + " 第 " + match.group(2) + " 行，第 " + match.group(3) + " 列）";
        String hint = output.contains("resolve import") || output.contains("Could not resolve")
                ? "请检查 import 的相对路径和依赖声明" : "请检查语法、导入路径和构建配置";
        return Result.defect("Vue 构建失败" + location + "，" + hint);
    }
}

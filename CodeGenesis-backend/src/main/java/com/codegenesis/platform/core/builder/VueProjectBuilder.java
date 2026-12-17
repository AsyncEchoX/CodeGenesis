package com.codegenesis.platform.core.builder;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Component
public class VueProjectBuilder {
    private static final int MAX_OUTPUT_LENGTH = 16_384;
    private static final Set<String> ENV = Set.of("PATH", "HOME", "USERPROFILE", "APPDATA", "LOCALAPPDATA", "TEMP",
            "TMP", "SYSTEMROOT", "SYSTEMDRIVE", "WINDIR", "COMSPEC", "PATHEXT", "LANG", "LC_ALL");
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
        File directory = new File(projectPath);
        if (!directory.isDirectory()) return Result.unavailable("构建目录不可用");
        if (!new File(directory, "package.json").isFile()) return Result.defect("Vue 项目缺少 package.json");
        var install = execute(directory, true, 300);
        if (!install.passed()) return install;
        var build = execute(directory, false, 180);
        if (!build.passed()) return build;
        if (!new File(directory, "dist").isDirectory()) return Result.defect("构建未生成 dist，请检查构建配置");
        return Result.ok();
    }

    private Result execute(File directory, boolean install, int timeoutSeconds) {
        String npm = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("windows") ? "npm.cmd" : "npm";
        ProcessBuilder builder = install ? new ProcessBuilder(npm, "install", "--no-audit", "--no-fund")
                : new ProcessBuilder(npm, "run", "build");
        builder.directory(directory).redirectErrorStream(true);
        builder.environment().keySet().removeIf(key -> !ENV.contains(key.toUpperCase(Locale.ROOT)));
        Process process = null;
        try {
            process = builder.start();
            var output = new StringBuffer();
            var running = process;
            var reader = Thread.ofVirtual().start(() -> drain(running, output));
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                return Result.unavailable("构建命令超时，请检查依赖和构建环境");
            }
            reader.join(1000);
            return process.exitValue() == 0 ? Result.ok() : diagnostic(install, output.toString());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.unavailable("构建已中断");
        } catch (IOException ex) {
            return Result.unavailable("无法启动 npm，请检查 Node.js 环境");
        } finally {
            if (process != null && process.isAlive()) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
        }
    }

    // Drain even after the limit. Neither logs nor model prompts should receive raw output.
    private void drain(Process process, StringBuffer output) {
        try (var reader = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
            char[] buf = new char[2048];
            int n;
            while ((n = reader.read(buf)) >= 0) {
                output.append(buf, 0, Math.min(n, MAX_OUTPUT_LENGTH - output.length()));
            }
        } catch (IOException ignored) {
            // Interrupted builds close the pipe.
        }
    }

    static Result diagnostic(boolean install, String output) {
        if (OUTAGE.matcher(output).find()) return Result.unavailable("构建环境或依赖服务不可用，请稍后再试");
        if (install) {
            if (output.contains("EJSONPARSE") || output.contains("ERESOLVE") || output.contains("ETARGET")
                    || output.contains("E404")) return Result.defect("请检查 package.json 格式、依赖名和版本兼容性");
            return Result.unavailable("安装依赖失败，请检查 npm 环境与网络");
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

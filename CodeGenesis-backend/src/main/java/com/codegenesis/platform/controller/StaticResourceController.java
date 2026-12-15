package com.codegenesis.platform.controller;

import com.codegenesis.platform.version.VersionLedger;
import com.codegenesis.platform.version.SnapshotStore;
import com.codegenesis.platform.constant.AppConstant;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * 静态资源访问
 */
@RestController
@RequestMapping("/static")
public class StaticResourceController {

    @jakarta.annotation.Resource
    private VersionLedger ledger;
    @jakarta.annotation.Resource
    private SnapshotStore snapshots;

    // 应用生成根目录（用于浏览）
    private static final String PREVIEW_ROOT_DIR = AppConstant.CODE_OUTPUT_ROOT_DIR;

    /**
     * 提供静态资源访问，支持目录重定向
     * 访问格式：http://localhost:8123/api/static/{deployKey}[/{fileName}]
     */
    @GetMapping("/{deployKey}/**")
    public ResponseEntity<Resource> serveStaticResource(
            @PathVariable String deployKey,
            HttpServletRequest request) {
        try {
            if (deployKey == null || deployKey.isBlank()
                    || deployKey.contains("..") || deployKey.contains("/") || deployKey.contains("\\")) {
                return ResponseEntity.badRequest().build();
            }
            Path rootPath = Paths.get(PREVIEW_ROOT_DIR).toAbsolutePath().normalize();
            Path appRootPath = rootPath.resolve(deployKey).normalize();
            if (!appRootPath.startsWith(rootPath)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }

            // 获取资源路径
            String mappingPath = (String) request.getAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE);
            String prefix = "/static/" + deployKey;
            String resourcePath = mappingPath != null && mappingPath.startsWith(prefix)
                    ? mappingPath.substring(prefix.length())
                    : "";

            // 如果是根目录访问（不带斜杠），重定向到带斜杠的URL
            if (resourcePath.isEmpty()) {
                HttpHeaders headers = new HttpHeaders();
                headers.add("Location", request.getRequestURI() + "/");
                return new ResponseEntity<>(headers, HttpStatus.MOVED_PERMANENTLY);
            }
            // 目录结尾斜杠默认返回该目录下的 index.html
            if (resourcePath.endsWith("/")) {
                resourcePath = resourcePath + "index.html";
            }

            String relativeSubPath = org.springframework.web.util.UriUtils.decode(
                    resourcePath.startsWith("/") ? resourcePath.substring(1) : resourcePath, java.nio.charset.StandardCharsets.UTF_8);
            var appKey = java.util.regex.Pattern.compile("(html|multi_file|vue_project)_([0-9]+)").matcher(deployKey);
            if (appKey.matches()) {
                long id = Long.parseLong(appKey.group(2));
                String type = appKey.group(1);
                var key = ledger.currentKey(id, type);
                if (key.isPresent()) {
                    var current = key.get();
                    if (relativeSubPath.startsWith("__version/")) {
                        String stamp = "__version/" + current.id() + "/";
                        if (!relativeSubPath.startsWith(stamp)) return ResponseEntity.notFound().build();
                        relativeSubPath = relativeSubPath.substring(stamp.length());
                    }
                    var snapshot = snapshots.read(id, current.key(), false);
                    if (type.equals("vue_project") && relativeSubPath.startsWith("dist/")) {
                        relativeSubPath = relativeSubPath.substring(5);
                    }
                    if (!snapshot.manifest().preview().containsKey(relativeSubPath)) return ResponseEntity.notFound().build();
                    appRootPath = snapshot.preview();
                }
            }
            Path targetPath = appRootPath.resolve(relativeSubPath).normalize();
            // 防止路径穿越逃逸出当前应用目录
            if (!targetPath.startsWith(appRootPath)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            // 若访问的是不带末尾斜杠的子目录，重定向补齐斜杠
            if (Files.isDirectory(targetPath)) {
                HttpHeaders headers = new HttpHeaders();
                headers.add("Location", request.getRequestURI() + "/");
                return new ResponseEntity<>(headers, HttpStatus.MOVED_PERMANENTLY);
            }
            // 检查普通文件是否存在
            if (!Files.exists(targetPath) || !Files.isRegularFile(targetPath)) {
                return ResponseEntity.notFound().build();
            }
            // 返回文件资源（禁用强缓存，确保二次对话重新生成后立即刷新）
            Resource resource = new FileSystemResource(targetPath.toFile());
            return ResponseEntity.ok()
                    .header("Content-Type", getContentTypeWithCharset(targetPath.getFileName().toString()))
                    .header("Cache-Control", "no-cache")
                    .body(resource);
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * 根据文件扩展名返回带字符编码的 Content-Type
     */
    static String getContentTypeWithCharset(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html; charset=UTF-8";
        if (lower.endsWith(".css")) return "text/css; charset=UTF-8";
        if (lower.endsWith(".js") || lower.endsWith(".mjs")) return "application/javascript; charset=UTF-8";
        if (lower.endsWith(".json") || lower.endsWith(".map")) return "application/json; charset=UTF-8";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".ico")) return "image/x-icon";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        if (lower.endsWith(".txt") || lower.endsWith(".md")) return "text/plain; charset=UTF-8";
        return "application/octet-stream";
    }
}

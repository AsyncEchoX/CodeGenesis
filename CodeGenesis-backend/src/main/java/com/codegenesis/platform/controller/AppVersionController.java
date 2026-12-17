package com.codegenesis.platform.controller;

import com.codegenesis.platform.common.BaseResponse;
import com.codegenesis.platform.common.ResultUtils;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import com.codegenesis.platform.service.UserService;
import com.codegenesis.platform.version.*;
import com.codegenesis.platform.version.VersionLedger.*;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Duration;
import java.util.UUID;

@RestController
@RequestMapping("/app/version")
@RequiredArgsConstructor
public class AppVersionController {
    public record Target(Long appId, Long versionId) {}
    public record Preview(String path, int expiresIn) {}
    public record StopRequest(Long appId, String requestId) {}
    private record Grant(long appId, long actor, String snapshot) {}

    private final VersionLedger ledger;
    private final VersionService versions;
    private final SnapshotStore store;
    private final UserService users;
    private final Cache<String, Grant> grants = Caffeine.newBuilder()
            .maximumSize(5000).expireAfterWrite(Duration.ofMinutes(10)).build();

    private long actor(HttpServletRequest request) {
        return users.getLoginUser(request).getId();
    }

    @GetMapping("/list")
    public BaseResponse<VersionService.History> list(@RequestParam long appId,
            @RequestParam(defaultValue = "2147483647") int beforeVersionNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest request) {
        return ResultUtils.success(versions.history(appId, actor(request), beforeVersionNo, pageSize));
    }

    @PostMapping("/baseline")
    public BaseResponse<Revision> baseline(@RequestBody Target target, HttpServletRequest request) {
        if (target.appId == null) throw new BusinessException(ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(versions.baseline(target.appId, actor(request)));
    }

    @GetMapping("/operation")
    public BaseResponse<Operation> operation(@RequestParam long appId, @RequestParam String requestId,
                                           HttpServletRequest request) {
        ledger.owner(appId, actor(request));
        return ResultUtils.success(ledger.operation(appId, requestId));
    }

    @PostMapping("/cancel")
    public BaseResponse<Operation> cancel(@RequestBody StopRequest body, HttpServletRequest request) {
        if (body.appId == null) throw new BusinessException(ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(versions.cancel(body.appId, actor(request), body.requestId));
    }

    @GetMapping("/report")
    public BaseResponse<GenerationReport> report(@RequestParam long appId, @RequestParam long versionId,
                                                  HttpServletRequest request) {
        return ResultUtils.success(versions.report(appId, actor(request), versionId));
    }

    @PostMapping("/restore")
    public BaseResponse<Revision> restore(@RequestBody VersionService.RestoreRequest body, HttpServletRequest request) {
        return ResultUtils.success(versions.restore(actor(request), body));
    }

    @GetMapping("/diff")
    public BaseResponse<VersionDiff.Summary> diff(@RequestParam long appId, @RequestParam long fromVersionId,
                                                  @RequestParam long toVersionId, HttpServletRequest request) {
        ledger.owner(appId, actor(request));
        return ResultUtils.success(VersionDiff.compare(versions.snapshot(appId, fromVersionId, false),
                versions.snapshot(appId, toVersionId, false)));
    }

    @GetMapping("/diff/file")
    public BaseResponse<VersionDiff.Details> file(@RequestParam long appId, @RequestParam long fromVersionId,
             @RequestParam long toVersionId, @RequestParam String fileKey, HttpServletRequest request) {
        ledger.owner(appId, actor(request));
        return ResultUtils.success(VersionDiff.file(versions.snapshot(appId, fromVersionId, false),
                versions.snapshot(appId, toVersionId, false), fileKey));
    }

    @PostMapping("/preview")
    public BaseResponse<Preview> preview(@RequestBody Target target, HttpServletRequest request) {
        if (target.appId == null || target.versionId == null) throw new BusinessException(ErrorCode.PARAMS_ERROR);
        long uid = actor(request);
        ledger.owner(target.appId, uid);
        var snapshot = versions.snapshot(target.appId, target.versionId, true);
        String token = UUID.randomUUID().toString();
        grants.put(token, new Grant(target.appId, uid, snapshot.key()));
        return ResultUtils.success(new Preview("/app/version/site/" + token + "/", 600));
    }

    // The opaque-origin iframe cannot rely on cookies. Each asset must carry the same short-lived grant.
    @GetMapping("/site/{token}/{*path}")
    public ResponseEntity<Resource> site(@PathVariable String token, @PathVariable String path) {
        var grant = grants.getIfPresent(token);
        if (grant == null) return ResponseEntity.notFound().build();
        try {
            ledger.owner(grant.appId, grant.actor);
            var snapshot = store.read(grant.appId, grant.snapshot, false);
            String name = path.replaceFirst("^/", "");
            if (name.isEmpty() || name.endsWith("/")) name += "index.html";
            if (!snapshot.manifest().preview().containsKey(name)) return ResponseEntity.notFound().build();
            var file = snapshot.preview().resolve(name);
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return ResponseEntity.notFound().build();
            return ResponseEntity.ok()
                    .header("Content-Type", StaticResourceController.getContentTypeWithCharset(name))
                    .header("Cache-Control", "private, no-store")
                    .header("Referrer-Policy", "no-referrer")
                    .header("X-Content-Type-Options", "nosniff")
                    .header("Content-Security-Policy", "sandbox allow-scripts; base-uri 'none'; form-action 'none'; object-src 'none'")
                    .body(new FileSystemResource(file));
        } catch (BusinessException ignored) {
            return ResponseEntity.notFound().build();
        }
    }
}

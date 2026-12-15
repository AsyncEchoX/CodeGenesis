package com.codegenesis.platform.version;

import com.codegenesis.platform.constant.AppConstant;
import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** A private journal lives beside (not inside) the public directory. Only directory renames occur under the app lock. */
@Component
@Slf4j
public class ReleaseStore {
    private final Path root = Path.of(AppConstant.CODE_DEPLOY_ROOT_DIR);

    private Path journal(long operation) {
        return root.getParent().resolve("release-work").resolve(Long.toString(operation));
    }

    public Path site(String key) {
        if (key == null || !key.matches("[a-zA-Z0-9_-]+")) throw new BusinessException(ErrorCode.PARAMS_ERROR, "部署标识无效");
        return root.resolve(key);
    }

    public void prepare(long operation, SnapshotStore.Snapshot snapshot) throws IOException {
        Files.createDirectories(root);
        Path tmp = journal(operation);
        Files.createDirectories(tmp.getParent());
        Files.createDirectory(tmp);
        if (!SnapshotStore.copyTree(snapshot.preview(), tmp.resolve("site"), false).equals(snapshot.manifest().preview())) {
            throw SnapshotStore.damaged();
        }
    }

    void install(long operation, String key, boolean first) {
        Path tmp = journal(operation);
        Path dest = site(key);
        try {
            if (Files.isSymbolicLink(dest) || (first && Files.exists(dest))) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "无法切换部署目录");
            }
            Files.writeString(tmp.resolve("key"), key, StandardOpenOption.CREATE_NEW);
            if (Files.exists(dest)) Files.move(dest, tmp.resolve("previous"));
            Files.move(tmp.resolve("site"), dest);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Called only for a failed/expired DEPLOY while the database still points to this operation. Idempotent. */
    void undoInstall(long operation) {
        Path tmp = journal(operation);
        Path marker = tmp.resolve("key");
        if (!Files.isRegularFile(marker)) return;
        try {
            Path dest = site(Files.readString(marker));
            Path prepared = tmp.resolve("site");
            Path backup = tmp.resolve("previous");
            if (!Files.exists(prepared) && Files.exists(dest)) Files.move(dest, prepared);
            if (Files.exists(backup)) Files.move(backup, dest);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    void cleanup(long operation) {
        try {
            FileSystemUtils.deleteRecursively(journal(operation));
        } catch (IOException ex) {
            log.warn("待清理发布暂存目录 {}", operation, ex);
        }
    }
}

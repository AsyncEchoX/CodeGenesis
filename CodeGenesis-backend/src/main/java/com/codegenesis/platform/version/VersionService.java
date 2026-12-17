package com.codegenesis.platform.version;

import com.codegenesis.platform.exception.BusinessException;
import com.codegenesis.platform.version.VersionLedger.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static com.codegenesis.platform.exception.ErrorCode.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class VersionService {
    public record History(List<Revision> records, Revision current, Revision deployed,
                          boolean hasDeployment, boolean legacy, Operation active, boolean hasMore) {}
    public record RestoreRequest(Long appId, Long targetVersionId, Long expectedCurrentVersionId, String requestId) {}

    private final VersionLedger ledger;
    private final ReleaseStore releases;
    private final SnapshotStore store;
    private final Map<Long, Sinks.Empty<Void>> running = new ConcurrentHashMap<>();

    @Scheduled(fixedDelay = 30_000)
    public void heartbeat() {
        running.forEach((id, signal) -> {
            if (!ledger.renew(id) && ledger.cancelled(id)) signal.tryEmitError(new BusinessException(GENERATION_CANCELLED));
        });
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    public void recoverExpired() {
        for (var op : ledger.expired()) {
            if (ledger.expire(op.appId(), op.id())) {
                releases.cleanup(op.id());
                store.discard(op.appId(), op.id());
            }
        }
    }

    @Scheduled(initialDelay = 120_000, fixedDelay = 3_600_000)
    public void cleanAbandoned() {
        for (var c : ledger.abandoned()) {
            try {
                if (ledger.quarantine(c)) store.discard(c.appId(), c.operationId());
            } catch (RuntimeException ex) {
                log.warn("稍后重试清理未提交的快照，操作 {}", c.operationId(), ex);
            }
        }
    }

    SnapshotStore.Snapshot seal(Ticket t) throws IOException {
        return store.seal(t.app().id(), t.op().id(), t.app().type(), key -> ledger.recordPending(t, key));
    }

    Ticket begin(long appId, long actor, String kind, Long expected, Long target, String requestId, String input) {
        return begin(appId, actor, kind, expected, target, requestId, input, GenerationMode.FAST);
    }

    Ticket begin(long appId, long actor, String kind, Long expected, Long target, String requestId, String input,
                 GenerationMode mode) {
        Ticket t = ledger.reserve(appId, actor, kind, expected, target, requestId, input, mode);
        if (!t.replay()) running.put(t.op().id(), Sinks.empty());
        return t;
    }

    Mono<Void> interruption(Ticket t) {
        return running.get(t.op().id()).asMono();
    }

    public Operation cancel(long appId, long actor, String requestId) {
        var operation = ledger.cancelGeneration(appId, actor, requestId);
        var signal = running.get(operation.id());
        if ("CANCELLED".equals(operation.state()) && signal != null) {
            signal.tryEmitError(new BusinessException(GENERATION_CANCELLED));
        }
        return operation;
    }

    void release(Ticket t) {
        if (!t.replay()) {
            running.remove(t.op().id());
            store.discard(t.app().id(), t.op().id());
        }
    }

    private interface Action<T> {
        T run() throws IOException;
    }

    private <T> T run(Ticket t, Action<T> job) {
        try {
            return job.run();
        } catch (Exception e) {
            ledger.fail(t, e);
            if (t.op().kind().equals("DEPLOY")) releases.cleanup(t.op().id());
            if (e instanceof BusinessException b) throw b;
            log.error("版本操作 {} 失败", t.op().id(), e);
            throw new BusinessException(OPERATION_ERROR, "操作未完成，请核对版本后重试");
        } finally {
            release(t);
        }
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public History history(long appId, long actor, int before, int size) {
        if (size < 1 || size > 50 || before < 1) throw new BusinessException(PARAMS_ERROR);
        AppState app = ledger.owner(appId, actor);
        var page = ledger.list(appId, before, size + 1);
        return new History(page.stream().limit(size).toList(),
                app.head() == null ? null : ledger.revision(appId, app.head()),
                app.online() == null ? null : ledger.revision(appId, app.online()),
                app.deployKey() != null && !app.deployKey().isBlank(), legacy(app), ledger.active(app), page.size() > size);
    }

    private boolean legacy(AppState app) {
        return app.head() == null && Files.exists(store.legacy(app.type(), app.id()), LinkOption.NOFOLLOW_LINKS);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public GenerationReport report(long appId, long actor, long versionId) {
        ledger.owner(appId, actor);
        var revision = ledger.revision(appId, versionId);
        return "GENERATE".equals(revision.kind()) ? store.readReport(appId, revision.operationId()) : null;
    }

    public SnapshotStore.Snapshot snapshot(long appId, long revisionId, boolean verify) {
        return store.read(appId, ledger.revision(appId, revisionId).snapshotKey(), verify);
    }

    /** A missing working tree is a new project. An existing tree must be imported before editing it. */
    public Revision baseline(long appId, long actor) {
        AppState app = ledger.owner(appId, actor);
        if (app.head() != null) return ledger.revision(appId, app.head());
        if (!legacy(app)) return null;
        Ticket t = begin(appId, actor, "BASELINE", 0L, null, null, "");
        return run(t, () -> {
            store.prepare(appId, t.op().id(), store.legacy(app.type(), appId));
            ledger.stage(t, "vue_project".equals(app.type()) ? "BUILDING" : "VERIFYING");
            var snapshot = seal(t);
            boolean matches = false;
            if (app.deployKey() != null && app.deployKey().matches("[a-zA-Z0-9_-]+")) {
                Path site = releases.site(app.deployKey());
                if (Files.isDirectory(site)) {
                    matches = SnapshotStore.copyTree(site, null, false).equals(snapshot.manifest().preview());
                }
            }
            String title = "vue_project".equals(app.type()) ? "接入历史版本时重新构建" : "接入历史版本时的应用";
            return ledger.commit(t, title, snapshot.key(), null, matches);
        });
    }

    public Revision restore(long actor, RestoreRequest request) {
        if (request == null || request.appId == null || request.targetVersionId == null ||
                request.expectedCurrentVersionId == null || request.requestId == null) throw new BusinessException(PARAMS_ERROR);
        Ticket t = begin(request.appId, actor, "RESTORE", request.expectedCurrentVersionId,
                request.targetVersionId, request.requestId, "");
        if (t.replay()) return ledger.revision(request.appId, t.op().resultVersionId());
        return run(t, () -> {
            ledger.stage(t, "VERIFYING");
            Revision target = ledger.revision(request.appId, request.targetVersionId);
            store.read(request.appId, target.snapshotKey(), true);
            return ledger.commit(t, "从 V" + target.versionNo() + " 恢复", target.snapshotKey(), null, false);
        });
    }

    public Path download(long appId, long actor) {
        AppState app = ledger.owner(appId, actor);
        return app.head() == null ? store.legacy(app.type(), appId) : snapshot(appId, app.head(), true).source();
    }

    public record Publication(String key, boolean replay) {}

    public Publication publish(long appId, long actor, Long expected, String requestId) {
        baseline(appId, actor);
        Ticket t = begin(appId, actor, "DEPLOY", expected, null, requestId, "");
        if (t.replay()) return new Publication(t.app().deployKey(), true);
        return run(t, () -> {
            if (t.app().head() == null) throw new BusinessException(OPERATION_ERROR, "请先生成应用");
            ledger.stage(t, "VERIFYING");
            var snapshot = snapshot(appId, t.app().head(), true);
            String key = t.app().deployKey();
            boolean first = key == null || key.isBlank();
            if (first) key = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            releases.prepare(t.op().id(), snapshot);
            ledger.publish(t, key);
            releases.cleanup(t.op().id());
            return new Publication(key, false);
        });
    }
}

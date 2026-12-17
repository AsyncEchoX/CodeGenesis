package com.codegenesis.platform.version;

import cn.hutool.core.util.IdUtil;
import com.codegenesis.platform.exception.BusinessException;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.*;

import static com.codegenesis.platform.exception.ErrorCode.*;
import static java.nio.charset.StandardCharsets.UTF_8;

/** Transactions only hold the app row for reservation and commit, never across AI or npm calls. */
@Repository
@RequiredArgsConstructor
public class VersionLedger {
    public record AppState(long id, long owner, String type, Long head, Long online, Long active, String deployKey) {}
    public record Revision(long id, int versionNo, String title, String kind, Long previousVersionId,
                           Long restoredFromVersionId, Integer restoredFromNo, LocalDateTime createTime, boolean unchanged,
                           @JsonIgnore String snapshotKey, @JsonIgnore long operationId) {}
    public record Operation(long id, String requestId, String kind, String state, Long resultVersionId, Integer resultVersionNo,
                            Integer errorCode, @JsonIgnore String hash) {}
    public record Ticket(AppState app, Operation op, Long target, boolean replay) {}
    public record Turn(String role, String text) {}

    private final JdbcTemplate db;
    private final ReleaseStore releases;
    private final SnapshotStore store;
    private final TransactionTemplate tx;

    private static final String REVISION = """
            SELECT v.*, src.versionNo restoredNo, v.snapshotKey=prev.snapshotKey unchanged FROM app_version v
            LEFT JOIN app_version prev ON prev.appId=v.appId AND prev.id=v.previousVersionId
            LEFT JOIN app_version src ON src.appId=v.appId AND src.id=v.restoredFromVersionId
            WHERE v.appId=?
            """;
    private static final RowMapper<Revision> VERSION_MAPPER = (r, i) -> new Revision(r.getLong("id"),
            r.getInt("versionNo"), r.getString("title"), r.getString("kind"), (Long) r.getObject("previousVersionId"),
            (Long) r.getObject("restoredFromVersionId"), (Integer) r.getObject("restoredNo"),
            r.getTimestamp("createTime").toLocalDateTime(), r.getBoolean("unchanged"), r.getString("snapshotKey"), r.getLong("operationId"));
    private static final String OPERATION = """
            SELECT o.*, v.versionNo resultVersionNo FROM app_version_operation o
            LEFT JOIN app_version v ON v.appId=o.appId AND v.id=o.resultVersionId
            WHERE o.appId=?
            """;
    private static final RowMapper<Operation> OP_MAPPER = (r, i) -> new Operation(r.getLong("id"),
            r.getString("requestId"), r.getString("kind"), r.getString("state"), (Long) r.getObject("resultVersionId"),
            (Integer) r.getObject("resultVersionNo"), (Integer) r.getObject("errorCode"), r.getString("requestHash"));

    private AppState app(long id, boolean lock) {
        return db.query("""
                SELECT id,userId,codeGenType,currentVersionId,deployedVersionId,activeOperationId,deployKey
                FROM app WHERE id=? AND isDelete=0
                """ + (lock ? " FOR UPDATE" : ""), (r, i) -> new AppState(id, r.getLong("userId"),
                r.getString("codeGenType"), (Long) r.getObject("currentVersionId"), (Long) r.getObject("deployedVersionId"),
                (Long) r.getObject("activeOperationId"), r.getString("deployKey")), id)
                .stream().findFirst().orElseThrow(() -> new BusinessException(NOT_FOUND_ERROR, "应用不存在"));
    }

    public AppState owner(long appId, long actorId) {
        return authorized(app(appId, false), actorId);
    }

    private AppState authorized(AppState app, long actor) {
        if (app.owner != actor) throw new BusinessException(NO_AUTH_ERROR, "仅应用所有者可管理历史版本");
        return app;
    }

    public Revision revision(long appId, long id) {
        return db.query(REVISION + " AND v.id=?", VERSION_MAPPER, appId, id).stream().findFirst()
                .orElseThrow(() -> new BusinessException(NOT_FOUND_ERROR, "找不到该应用的版本"));
    }

    public List<Revision> list(long appId, int before, int size) {
        return db.query(REVISION + " AND v.versionNo<? ORDER BY v.versionNo DESC LIMIT ?", VERSION_MAPPER,
                appId, before, size);
    }

    public Map<Long, Integer> messageVersions(long appId, List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        var values = new ArrayList<Object>();
        values.add(appId);
        values.addAll(ids);
        String slots = String.join(",", Collections.nCopies(ids.size(), "?"));
        Map<Long, Integer> refs = new HashMap<>();
        db.query("""
                SELECT c.id, v.versionNo FROM chat_history c JOIN app_version v
                ON c.operationId=v.operationId AND c.appId=v.appId
                WHERE c.appId=? AND c.messageType='ai' AND c.id IN (
                """ + slots + ")", r -> { refs.put(r.getLong(1), r.getInt(2)); }, values.toArray());
        return refs;
    }

    public record Current(long id, String key) {}

    public Optional<Current> currentKey(long appId, String type) {
        return db.query("""
                SELECT v.id,v.snapshotKey FROM app a JOIN app_version v ON v.appId=a.id AND v.id=a.currentVersionId
                WHERE a.id=? AND a.codeGenType=? AND a.isDelete=0
                """, (r, i) -> new Current(r.getLong(1),r.getString(2)), appId, type).stream().findFirst();
    }

    public Operation operation(long appId, String requestId) {
        return db.query(OPERATION + " AND o.requestId=?",
                OP_MAPPER, appId, requestId).stream().findFirst().orElse(null);
    }

    public Operation active(AppState a) {
        if (a.active == null) return null;
        return db.query(OPERATION + " AND o.id=? AND o.leaseUntil>NOW(3)",
                OP_MAPPER, a.id, a.active).stream().findFirst().orElse(null);
    }

    public record Expired(long appId, long id) {}

    public List<Expired> expired() {
        return db.query("""
                SELECT appId,id FROM app_version_operation WHERE leaseUntil<=NOW(3)
                AND state IN ('RUNNING','BUILDING','VERIFYING') LIMIT 100
                """, (r, i) -> new Expired(r.getLong(1),r.getLong(2)));
    }

    public boolean expire(long appId, long operation) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            if (db.update("UPDATE app SET activeOperationId=NULL WHERE id=? AND activeOperationId=?", appId, operation) == 0) return false;
            if (db.update("""
                    UPDATE app_version_operation SET state='EXPIRED',errorCode=40901 WHERE id=? AND leaseUntil<=NOW(3)
                    AND state IN ('RUNNING','BUILDING','VERIFYING')
                    """, operation) == 0) {
                status.setRollbackOnly();
                return false;
            }
            releases.undoInstall(operation);
            store.removeReport(appId, operation);
            return true;
        }));
    }

    public Ticket reserve(long appId, long actor, String kind, Long expected, Long target, String requestId, String input) {
        return reserve(appId, actor, kind, expected, target, requestId, input, GenerationMode.FAST);
    }

    Ticket reserve(long appId, long actor, String kind, Long expected, Long target, String requestId, String input,
                   GenerationMode mode) {
        String rid = requestId == null ? UUID.randomUUID().toString() : requestId;
        if (!rid.matches("[a-zA-Z0-9_-]{8,72}")) throw new BusinessException(PARAMS_ERROR, "请求编号无效");
        // Preserve hashes of older clients. A retry may never silently change the execution policy.
        String scope = mode == GenerationMode.FAST ? kind : kind + "/" + mode;
        String hash = SnapshotStore.hash((scope + ":" + expected + ":" + target + ":" + input).getBytes(UTF_8));
        AppState before = owner(appId, actor);
        if (before.active != null && active(before) == null && expire(appId, before.active)) {
            releases.cleanup(before.active);
            store.discard(appId, before.active);
        }
        return tx.execute(status -> {
            AppState app = authorized(app(appId, true), actor);
            Operation existing = operation(appId, rid);
            if (existing != null) {
                if (!hash.equals(existing.hash)) throw new BusinessException(VERSION_REQUEST_CONFLICT);
                if (!"SUCCEEDED".equals(existing.state)) {
                    if (existing.errorCode == null) throw new BusinessException(VERSION_BUSY);
                    throw new BusinessException(existing.errorCode, "该操作已结束，请使用新的请求重试");
                }
                return new Ticket(app, existing, target, true);
            }
            if (app.active != null) throw new BusinessException(VERSION_BUSY);
            if (expected != null && !Objects.equals(app.head, expected == 0 ? null : expected)) {
                throw new BusinessException(VERSION_STALE);
            }
            if (target != null) {
                revision(appId, target);
                if (target.equals(app.head)) throw new BusinessException(PARAMS_ERROR, "已经是当前版本");
            }
            long id = IdUtil.getSnowflakeNextId();
            db.update("""
                    INSERT INTO app_version_operation
                    (id,appId,requestId,requestHash,actorId,kind,expectedVersionId,targetVersionId,state,leaseUntil)
                    VALUES(?,?,?,?,?,?,?,?,'RUNNING',DATE_ADD(NOW(3),INTERVAL 3 MINUTE))
                    """, id, appId, rid, hash, actor, kind, app.head, target);
            db.update("UPDATE app SET activeOperationId=? WHERE id=?", id, appId);
            if (kind.equals("GENERATE")) message(app, id, "user", input);
            return new Ticket(app, new Operation(id, rid, kind, "RUNNING", null, null, null, hash), target, false);
        });
    }

    private void message(AppState app, long opId, String role, String text) {
        if (text == null || text.isBlank()) return;
        db.update("INSERT INTO chat_history(id,appId,userId,operationId,messageType,message) VALUES(?,?,?,?,?,?)",
                IdUtil.getSnowflakeNextId(), app.id, app.owner, opId, role, text);
    }

    public void stage(Ticket t, String state) {
        int count = db.update("""
                UPDATE app_version_operation SET state=?,leaseUntil=DATE_ADD(NOW(3),INTERVAL 3 MINUTE)
                WHERE id=? AND state IN ('RUNNING','BUILDING','VERIFYING') AND leaseUntil>NOW(3)
                """, state, t.op.id);
        if (count != 1) throw new BusinessException(VERSION_STALE);
    }

    void recordPending(Ticket t, String key) {
        if (db.update("""
                UPDATE app_version_operation SET pendingSnapshotKey=?
                WHERE id=? AND appId=? AND state IN ('BUILDING','VERIFYING') AND leaseUntil>NOW(3)
                """, key, t.op.id, t.app.id) != 1) throw new BusinessException(VERSION_STALE);
    }

    record Candidate(long appId, long operationId, String key) {}

    List<Candidate> abandoned() {
        return db.query("""
                SELECT o.appId,o.id,o.pendingSnapshotKey FROM app_version_operation o
                JOIN app a ON a.id=o.appId AND a.activeOperationId IS NULL
                WHERE o.state IN ('FAILED','CANCELLED','EXPIRED') AND o.pendingSnapshotKey IS NOT NULL
                AND o.updateTime < DATE_SUB(NOW(3), INTERVAL 1 DAY) ORDER BY o.updateTime LIMIT 50
                """, (r, i) -> new Candidate(r.getLong(1), r.getLong(2), r.getString(3)));
    }

    boolean quarantine(Candidate c) {
        return Boolean.TRUE.equals(tx.execute(status -> {
            // A newer generation can reuse the same key. Check again while new writers are excluded.
            if (db.queryForList("SELECT id FROM app WHERE id=? AND activeOperationId IS NULL FOR UPDATE",
                    Long.class, c.appId).isEmpty()) return false;
            if (db.update("""
                    UPDATE app_version_operation SET pendingSnapshotKey=NULL
                    WHERE appId=? AND id=? AND pendingSnapshotKey=? AND state IN ('FAILED','CANCELLED','EXPIRED')
                    AND updateTime < DATE_SUB(NOW(3), INTERVAL 1 DAY)
                    """, c.appId, c.operationId, c.key) != 1) return false;
            if (db.queryForList("SELECT id FROM app_version WHERE appId=? AND snapshotKey=? LIMIT 1",
                    Long.class, c.appId, c.key).isEmpty()) {
                store.quarantine(c.appId, c.operationId, c.key);
            }
            return true;
        }));
    }

    boolean renew(long opId) {
        return db.update("""
                UPDATE app_version_operation SET leaseUntil=DATE_ADD(NOW(3),INTERVAL 3 MINUTE)
                WHERE id=? AND state IN ('RUNNING','BUILDING','VERIFYING') AND leaseUntil>NOW(3)
                """, opId) == 1;
    }

    boolean cancelled(long opId) {
        return db.queryForObject("SELECT COUNT(*) FROM app_version_operation WHERE id=? AND state='CANCELLED'",
                Integer.class, opId) == 1;
    }

    /** A delayed stop must never affect the next generation or a different kind of operation. */
    Operation cancelGeneration(long appId, long actor, String requestId) {
        if (requestId == null || !requestId.matches("[a-zA-Z0-9_-]{8,72}")) throw new BusinessException(PARAMS_ERROR);
        return tx.execute(status -> {
            var current = authorized(app(appId, true), actor);
            var operation = operation(appId, requestId);
            if (operation == null) throw new BusinessException(NOT_FOUND_ERROR, "未找到本次生成，请刷新后重试");
            if (!"GENERATE".equals(operation.kind)) throw new BusinessException(PARAMS_ERROR, "只能停止生成操作");
            if (!Objects.equals(current.active, operation.id)) return operation;
            finishFailure(new Ticket(current, operation, null, false), null);
            return operation(appId, requestId);
        });
    }

    private void check(Ticket t) {
        var current = authorized(app(t.app.id, true), t.app.owner);
        if (!Objects.equals(current.head, t.app.head) || !Objects.equals(current.active, t.op.id)
                || active(current) == null) throw new BusinessException(VERSION_STALE);
    }

    private void success(Ticket t, long id) {
        db.update("UPDATE app_version_operation SET state='SUCCEEDED',resultVersionId=?,pendingSnapshotKey=NULL WHERE id=?", id, t.op.id);
    }

    public Revision commit(Ticket t, String title, String snapshot, String aiText, boolean baselineOnline) {
        return commit(t, title, snapshot, aiText, baselineOnline, null);
    }

    Revision commit(Ticket t, String title, String snapshot, String aiText, boolean baselineOnline,
                    GenerationReport report) {
        if (t.replay) return revision(t.app.id, t.op.resultVersionId);
        return tx.execute(status -> {
            check(t);
            AppState app = t.app;
            if (report != null) {
                try {
                    store.writeReport(app.id, t.op.id, report);
                } catch (java.io.IOException ex) {
                    throw new BusinessException(OPERATION_ERROR, "写入运行报告失败，工作版本未改变");
                }
            }
            long id = IdUtil.getSnowflakeNextId();
            int no = app.head == null ? 1 : revision(app.id, app.head).versionNo + 1;
            db.update("""
                    INSERT INTO app_version
                    (id,appId,versionNo,operationId,kind,previousVersionId,restoredFromVersionId,snapshotKey,codeGenType,title,createdBy)
                    VALUES(?,?,?,?,?,?,?,?,?,?,?)
                    """, id, app.id, no, t.op.id, t.op.kind, app.head, t.target, snapshot, app.type, title, app.owner);
            message(app, t.op.id, "ai", aiText);
            db.update("""
                    UPDATE app SET currentVersionId=?,deployedVersionId=?,activeOperationId=NULL,editTime=NOW()
                    WHERE id=?
                    """, id, baselineOnline ? Long.valueOf(id) : app.online, app.id);
            success(t, id);
            return revision(app.id, id);
        });
    }

    public void publish(Ticket t, String deployKey) {
        tx.executeWithoutResult(status -> {
            check(t);
            releases.install(t.op.id, deployKey, t.app.deployKey == null || t.app.deployKey.isBlank());
            db.update("""
                    UPDATE app SET deployedVersionId=?,deployKey=?,deployedTime=NOW(),activeOperationId=NULL WHERE id=?
                    """, t.app.head, deployKey, t.app.id);
            success(t, t.app.head);
        });
    }

    public void fail(Ticket t, Throwable cause) {
        if (t.replay) return;
        tx.executeWithoutResult(status -> finishFailure(t, cause));
    }

    private void finishFailure(Ticket t, Throwable cause) {
        int released = db.update("UPDATE app SET activeOperationId=NULL WHERE id=? AND activeOperationId=?",
                t.app.id, t.op.id);
        if (released == 0) return;
        if (t.op.kind.equals("DEPLOY")) releases.undoInstall(t.op.id);
        int code = cause instanceof BusinessException b ? b.getCode()
                : cause == null && t.op.kind.equals("GENERATE") ? GENERATION_CANCELLED.getCode() : OPERATION_ERROR.getCode();
        db.update("UPDATE app_version_operation SET state=?,errorCode=? WHERE id=?",
                cause == null ? "CANCELLED" : "FAILED", code, t.op.id);
        if (t.op.kind.equals("GENERATE")) {
            store.removeReport(t.app.id, t.op.id);
            message(t.app, t.op.id, "ai", cause == null ? "生成已中断，未创建版本。" : "本次生成失败，工作版本未改变。");
        }
    }

    /** Follow the content lineage. RESTORE never imports the reverted branch's requests. */
    public List<Turn> turns(AppState app) {
        List<Turn> turns = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        Long cursor = app.head;
        int remaining = 32_000;
        while (cursor != null && seen.size() < 128 && seen.add(cursor) && turns.size() < 20 && remaining > 0) {
            Revision version = revision(app.id, cursor);
            if (version.restoredFromVersionId != null) {
                cursor = version.restoredFromVersionId;
                continue;
            }
            List<Turn> pair = db.query("""
                    SELECT messageType,message FROM chat_history WHERE appId=? AND operationId=? AND isDelete=0
                    ORDER BY id
                    """, (r, i) -> new Turn(r.getString(1), r.getString(2)), app.id, version.operationId);
            if (pair.size() == 2) {
                int chars = pair.getFirst().text.length() + pair.getLast().text.length();
                if (chars > remaining) break;
                turns.addAll(0, pair);
                remaining -= chars;
            }
            cursor = version.previousVersionId;
        }
        return turns;
    }
}

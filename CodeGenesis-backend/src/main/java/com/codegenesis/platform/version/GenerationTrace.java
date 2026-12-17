package com.codegenesis.platform.version;

import com.codegenesis.platform.ai.DevelopmentStream;
import com.codegenesis.platform.version.GenerationReport.Changes;
import com.codegenesis.platform.version.GenerationReport.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Owned by a single subscription. Only completed steps and the current step leave the harness. */
final class GenerationTrace {
    private final GenerationMode mode;
    private final long started = System.nanoTime();
    private final List<Step> steps = new ArrayList<>();
    private long stepStarted;
    private int round;
    private Changes changes;

    GenerationTrace(GenerationMode mode) {
        this.mode = mode;
    }

    synchronized void start(String phase, int attempt) {
        round = attempt;
        stepStarted = System.nanoTime();
        steps.add(new Step(phase, round, "RUNNING", "", 0, null, null, null, null, null));
    }

    synchronized void finishDevelopment(DevelopmentStream.Usage usage) {
        var current = steps.getLast();
        String detail = round == 1 ? "开发 Agent 已完成输出" : "已按反馈更新候选代码";
        steps.set(steps.size() - 1, new Step(current.phase(), round, "PASSED", detail, elapsed(stepStarted),
                null, null, null, usage.calls() == 0 ? null : usage.calls(), usage.tokens()));
    }

    synchronized void finish(String status, String detail) {
        finish(status, detail, null);
    }

    synchronized void finish(String status, String detail, CodeReviewer.Verdict verdict) {
        if (steps.isEmpty()) return;
        Step current = steps.getLast();
        if (!current.status().equals("RUNNING")) return;
        steps.set(steps.size() - 1, new Step(current.phase(), round, status, detail, elapsed(stepStarted),
                verdict == null ? null : verdict.files(), verdict == null ? null : verdict.omitted(),
                verdict == null ? null : verdict.truncated(), verdict == null ? null : 1,
                verdict == null ? null : verdict.tokens()));
    }

    synchronized void compare(SnapshotStore.Snapshot base, SnapshotStore.Snapshot candidate) {
        Map<String, SnapshotStore.Entry> before = base == null ? Map.of() : base.manifest().source();
        var after = candidate.manifest().source();
        int added = 0, modified = 0;
        for (var file : after.entrySet()) {
            var old = before.get(file.getKey());
            if (old == null) added++;
            else if (!old.equals(file.getValue())) modified++;
        }
        changes = new Changes(added, modified, before.size() + added - after.size());
    }

    synchronized GenerationReport snapshot() {
        return new GenerationReport(mode, round, mode.attempts(), elapsed(started), changes, List.copyOf(steps));
    }

    private static long elapsed(long since) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - since);
    }
}

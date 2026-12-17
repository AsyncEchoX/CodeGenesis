package com.codegenesis.platform.version;

import java.util.List;

/** Public, immutable view. Never include model credentials, chat messages, tool output or source. */
public record GenerationReport(
        GenerationMode mode, int attempt, int maxAttempts, long durationMs,
        Changes changes, List<Step> steps) {
    public record Changes(int added, int modified, int deleted) {}

    public record Step(String phase, int attempt, String status, String detail, long durationMs,
                       Integer reviewedFiles, Integer omittedFiles, Integer truncatedFiles,
                       Integer modelCalls, Integer tokens) {}
}

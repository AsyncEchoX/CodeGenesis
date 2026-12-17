package com.codegenesis.platform.core.builder;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VueProjectBuilderTest {
    @Test
    void diagnosticContainsOnlyAnActionablePositionAndNeverRawBuildOutput() {
        var result = VueProjectBuilder.diagnostic(false, "error at /private/path/src/App.vue:47:12\ninternal-details");
        assertTrue(result.repairable());
        assertTrue(result.message().contains("App.vue 第 47 行，第 12 列"));
        assertFalse(result.message().contains("private"));
        assertFalse(result.message().contains("internal-details"));
        assertFalse(VueProjectBuilder.diagnostic(false, "EACCES").repairable());
        assertFalse(VueProjectBuilder.diagnostic(true, "ETIMEDOUT").repairable());
        assertFalse(VueProjectBuilder.diagnostic(true, "unknown").repairable());
        assertTrue(VueProjectBuilder.diagnostic(true, "EJSONPARSE").repairable());
    }
}

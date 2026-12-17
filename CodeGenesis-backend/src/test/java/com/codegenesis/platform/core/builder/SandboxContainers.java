package com.codegenesis.platform.core.builder;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Inspect only containers created by the sandbox runner. Never remove containers by label. */
public final class SandboxContainers {
    private SandboxContainers() {}

    public static Set<String> containers() throws Exception {
        Process ps = new ProcessBuilder("docker", "ps", "-aq", "--filter", "label=org.codegenesis.role=vue-build").start();
        try {
            assertTrue(ps.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, ps.exitValue());
            return new HashSet<>(new String(ps.getInputStream().readAllBytes(), UTF_8).lines().toList());
        } finally {
            if (ps.isAlive()) ps.destroyForcibly();
        }
    }
}

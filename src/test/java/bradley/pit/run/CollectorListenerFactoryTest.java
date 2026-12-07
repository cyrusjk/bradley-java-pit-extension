/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.config.ReportOptions;

/**
 * Blind acceptance tests for the P5.4 listener factory, derived from
 * {@code docs/contracts/P5.4.md} and the S1 skeleton's public API only.
 * {@link CollectorListenerFactory#name} and {@link CollectorListenerFactory#getListener} throw, so
 * every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P5.4#O<n>} — in its {@code spec:} line.
 */
class CollectorListenerFactoryTest {

    @Test
    void nameIsExactlyBradley() {
        // spec: P5.4#O3 — the feature name is exactly "bradley", so PIT loads this listener and no
        // other plugin collides with it.
        assertEquals("bradley", new CollectorListenerFactory().name());
    }

    @Test
    void getListenerReturnsANonNullDistinctListener(@TempDir Path tempDir) {
        // spec: P5.4#O4 — a classpath carrying a compiled class yields a non-null listener, distinct
        // across calls, never a no-op that collects nothing.
        ListenerArguments args = listenerArguments(tempDir);
        CollectorListenerFactory factory = new CollectorListenerFactory();

        MutationResultListener first = factory.getListener(new Properties(), args);
        MutationResultListener second = factory.getListener(new Properties(), args);

        assertNotNull(first, "the factory must return a real listener, not a no-op");
        assertNotSame(first, second, "each call must return a distinct listener");
    }

    private static ListenerArguments listenerArguments(Path tempDir) {
        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(tempDir.toString()));
        return new ListenerArguments(null, null, null, null, 0L, false, options, List.of());
    }
}

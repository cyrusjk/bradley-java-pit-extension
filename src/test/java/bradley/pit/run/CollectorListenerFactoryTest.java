/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.config.ReportOptions;
import org.pitest.plugin.Feature;
import org.pitest.plugin.FeatureParameter;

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

    @Test
    void failOnCriticalThrowsWhenACriticalFindingExists() {
        // spec: P7.1#O7 — a CRITICAL finding fails the run, after every mutant has been processed.
        MutationFinding critical = MutationFinding.of(
                MutantKey.of("h", "OP", "<none>"), "F.java", 1, MutantStatus.SURVIVED, "d",
                Stake.of(StakeLevel.CRITICAL, Set.of(), ""));
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> CollectorListenerFactory.failOnCritical(List.of(critical)));
        assertTrue(e.getMessage().contains("CRITICAL"));
    }

    @Test
    void failOnCriticalIsANoOpWithoutACriticalFinding() {
        // spec: P7.1#O7 — no CRITICAL finding, no failure.
        MutationFinding normal = MutationFinding.of(
                MutantKey.of("h", "OP", "<none>"), "F.java", 1, MutantStatus.SURVIVED, "d",
                Stake.normal());
        assertDoesNotThrow(() -> CollectorListenerFactory.failOnCritical(List.of(normal)));
    }

    @Test
    void providesDeclaresTheCoverageFeature() {
        // spec: P6.6 — the feature is named "bradley", on by default, and carries the coverage-series
        // (coveragePath/coverageRetention) parameters the listener reads from args.settings(). The
        // mutation series is retired (derived from the delta log), so no metrics parameters remain.
        Feature feature = new CollectorListenerFactory().provides();
        assertEquals("bradley", feature.name());
        assertTrue(feature.isOnByDefault());
        List<String> params = feature.params().stream()
                .map(FeatureParameter::name)
                .collect(java.util.stream.Collectors.toList());
        assertEquals(List.of("coveragePath", "coverageRetention", "historyPath", "domainFailThreshold"),
                params);
    }

    private static ListenerArguments listenerArguments(Path tempDir) {
        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(tempDir.toString()));
        return new ListenerArguments(null, null, null, null, 0L, false, options, List.of());
    }
}

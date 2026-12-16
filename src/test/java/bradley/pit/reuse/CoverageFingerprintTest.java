/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for {@link CoverageFingerprint}, derived from {@code docs/history/contracts/P6.3.md}.
 * Each test names the contract row it encodes in its {@code spec:} line.
 */
class CoverageFingerprintTest {

    @Test
    void sameHashesYieldAnOrderIndependentDeterministicFingerprint() {
        // spec: P6.3#I4 — the fingerprint is content-addressed over the hashes alone: the same
        // hashes produce the same value across calls and regardless of order.
        List<String> hashes = List.of("h:testA", "h:testB");
        List<String> reversed = List.of("h:testB", "h:testA");

        String fingerprint = CoverageFingerprint.compute(hashes);
        String again = CoverageFingerprint.compute(hashes);
        String reversedFingerprint = CoverageFingerprint.compute(reversed);

        assertEquals(fingerprint, again, "compute is deterministic");
        assertEquals(fingerprint, reversedFingerprint, "the fingerprint is order-independent");
    }

    @Test
    void addedCoveringTestChangesTheFingerprint() {
        // spec: P6.3#O4 — a new covering test is added, so the set of hashes grows and the
        // fingerprint changes (the survivor must re-run).
        String without = CoverageFingerprint.compute(List.of("h:testA"));
        String with = CoverageFingerprint.compute(List.of("h:testA", "h:testB"));

        assertNotEquals(without, with, "an added covering test changes the fingerprint");
    }

    @Test
    void removedCoveringTestChangesTheFingerprint() {
        // spec: P6.3#I2 — a covering test removed from the set changes the fingerprint, so a
        // survivor is no longer trusted.
        String with = CoverageFingerprint.compute(List.of("h:testA", "h:testB"));
        String without = CoverageFingerprint.compute(List.of("h:testA"));

        assertNotEquals(with, without, "a removed covering test changes the fingerprint");
    }

    @Test
    void editedCoveringTestChangesTheFingerprint() {
        // spec: P6.3#O5 — a covering test's body changes, so its content hash changes and the
        // fingerprint changes (the survivor must re-run).
        String before = CoverageFingerprint.compute(List.of("h:testA-v1"));
        String after = CoverageFingerprint.compute(List.of("h:testA-v2"));

        assertNotEquals(before, after, "an edited covering test changes the fingerprint");
    }

    @Test
    void renamedOrReformattedTestKeepsTheFingerprint() {
        // spec: P6.3#O8, P6.3#I4 — a rename or reformat leaves the content hash fixed, so the
        // fingerprint is unchanged (the mutant is reused).
        String before = CoverageFingerprint.compute(List.of("h:testA"));
        String after = CoverageFingerprint.compute(List.of("h:testA"));

        assertEquals(before, after, "a rename/reformat keeps the content hash, hence the fingerprint");
    }
}

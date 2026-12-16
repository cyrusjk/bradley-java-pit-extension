/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for {@link RatchetGate}, derived from {@code docs/history/contracts/P5.3.md} and
 * the S1 skeleton's public types only. The skeleton's {@code check()} throws
 * {@link UnsupportedOperationException}, so every test here is red until S5 implements it. Each
 * test names the contract row it encodes — {@code P5.3#O<n>} or {@code P5.3#I<n>} — in its
 * {@code spec:} line.
 */
class RatchetGateTest {

    private static MutantResult killed() {
        return MutantResult.of(MutantStatus.KILLED, "com.example.T");
    }

    private static MutantResult survived() {
        return MutantResult.of(MutantStatus.SURVIVED, null);
    }

    private static MutantResult noCoverage() {
        return MutantResult.of(MutantStatus.NO_COVERAGE, null);
    }

    private static MutantKey key(String hash) {
        return MutantKey.of(hash, "bradley.FIELD_WRITES", "10");
    }

    @Test
    void regressionsAreSortedByOperatorThenDelta() {
        // spec: P5.3#I3 — the gate is deterministic: two equal maps gate the same way, which needs
        // a total order on the regression list. The operator and delta tie-breaks are asserted here
        // ("10" precedes "2" lexicographically); the hash tie-break is pinned separately below.
        MutantKey deltaTen = MutantKey.of("z", "bradley.FIELD_WRITES", "10");
        MutantKey deltaTwoHashA = MutantKey.of("a", "bradley.FIELD_WRITES", "2");
        MutantKey deltaTwoHashB = MutantKey.of("b", "bradley.FIELD_WRITES", "2");

        RatchetResult result = RatchetGate.check(
                Map.of(deltaTen, survived(), deltaTwoHashA, survived(), deltaTwoHashB, survived()),
                Baseline.of(Map.of(deltaTen, killed(), deltaTwoHashA, killed(), deltaTwoHashB, killed())));

        assertEquals(3, result.getRegressions().size(), "three regressions, three entries");
        assertEquals(deltaTen, result.getRegressions().get(0), "delta \"10\" sorts before \"2\"");
        assertTrue(result.getRegressions().contains(deltaTwoHashA), "both delta-2 mutants are listed");
        assertTrue(result.getRegressions().contains(deltaTwoHashB), "both delta-2 mutants are listed");
    }

    @Test
    void regressionsAreSortedByHashTieBreak() {
        // spec: P5.3#I3 — the hash tie-break is deterministic: two mutants with the same operator
        // and delta are sorted by their method content hash. This kills the REMOVE_CHAINED_CALL
        // mutant at line 35 (removing .thenComparing(MutantKey::getMethodContentHash)).
        // Insert in reverse hash order through a LinkedHashMap so the baseline's iteration order is
        // fixed and opposite to the expected result: without the tie-break the stable sort keeps
        // bbb first and the test fails regardless of the JVM's Map.of salt.
        MutantKey hashA = MutantKey.of("aaa", "bradley.FIELD_WRITES", "1");
        MutantKey hashB = MutantKey.of("bbb", "bradley.FIELD_WRITES", "1");
        Map<MutantKey, MutantResult> baselineResults = new LinkedHashMap<>();
        baselineResults.put(hashB, killed());
        baselineResults.put(hashA, killed());
        Map<MutantKey, MutantResult> currentResults = new LinkedHashMap<>();
        currentResults.put(hashB, survived());
        currentResults.put(hashA, survived());

        // Both are regressions (KILLED -> SURVIVED)
        RatchetResult result = RatchetGate.check(currentResults, Baseline.of(baselineResults));

        assertEquals(2, result.getRegressions().size(), "two regressions");
        // The hash tie-break should sort "aaa" before "bbb"
        assertEquals(hashA, result.getRegressions().get(0), "hash \"aaa\" sorts before \"bbb\"");
        assertEquals(hashB, result.getRegressions().get(1), "hash \"bbb\" sorts after \"aaa\"");
    }

    @Test
    void killedToSurvivedFailsAndListsTheRegression() {
        // spec: P5.3#O5 — a mutant KILLED in the baseline and SURVIVED now fails the gate and is
        // listed as a regression.
        MutantKey regressed = key("killed-to-survived");
        RatchetResult result =
                RatchetGate.check(Map.of(regressed, survived()), Baseline.of(Map.of(regressed, killed())));

        assertFalse(result.getPassed(), "a KILLED->SURVIVED mutant fails the gate");
        assertEquals(List.of(regressed), result.getRegressions(), "the regressed mutant is listed");
    }

    @Test
    void regressionNotMaskedByAnUnrelatedImprovement() {
        // spec: P5.3#O5 — the gate is per-mutant, not a score: one KILLED->SURVIVED regression plus
        // one SURVIVED->KILLED improvement still fails on the regression, and lists only it.
        MutantKey regressed = key("killed-to-survived");
        MutantKey improved = key("survived-to-killed");

        RatchetResult result = RatchetGate.check(
                Map.of(regressed, survived(), improved, killed()),
                Baseline.of(Map.of(regressed, killed(), improved, survived())));

        assertFalse(result.getPassed(), "the gate still fails on the regression");
        assertEquals(List.of(regressed), result.getRegressions(),
                "only the KILLED->SURVIVED mutant is a regression");
    }

    @Test
    void killedToKilledPassesWithNoRegression() {
        // spec: P5.3#O6 — a mutant KILLED in the baseline and KILLED now passes and lists nothing.
        MutantKey stable = key("killed-to-killed");
        RatchetResult result =
                RatchetGate.check(Map.of(stable, killed()), Baseline.of(Map.of(stable, killed())));

        assertTrue(result.getPassed(), "a KILLED->KILLED mutant passes the gate");
        assertEquals(List.of(), result.getRegressions(), "no regression is listed");
    }

    @Test
    void survivedToSurvivedPassesAndIsNotARegression() {
        // spec: P5.3#O6 — a mutant that stays non-killed (SURVIVED->SURVIVED) is not a regression:
        // gating is on lost coverage only, never on pre-existing survival.
        MutantKey survivor = key("survived-to-survived");
        RatchetResult result = RatchetGate.check(
                Map.of(survivor, survived()), Baseline.of(Map.of(survivor, survived())));

        assertTrue(result.getPassed(), "a SURVIVED->SURVIVED mutant passes the gate");
        assertEquals(List.of(), result.getRegressions(), "a surviving mutant is not a regression");
    }

    @Test
    void removedKilledMutantIsNotARegression() {
        // spec: P5.3#O4 — a mutant KILLED in the baseline and absent now is a removal, not a
        // regression: absence must not read as non-killed.
        MutantKey removed = key("removed");
        RatchetResult result =
                RatchetGate.check(Map.of(), Baseline.of(Map.of(removed, killed())));

        assertTrue(result.getPassed(), "a removed mutant does not fail the gate");
        assertEquals(List.of(), result.getRegressions(), "a removed mutant is not a regression");
    }

    @Test
    void killedToNoCoverageIsStillARegression() {
        // spec: P5.3 Open questions — KILLED->NO_COVERAGE is still "not killed now", so the
        // contract treats it as a regression just like KILLED->SURVIVED.
        MutantKey eroded = key("killed-to-no-coverage");
        RatchetResult result = RatchetGate.check(
                Map.of(eroded, noCoverage()), Baseline.of(Map.of(eroded, killed())));

        assertFalse(result.getPassed(), "KILLED->NO_COVERAGE fails the gate");
        assertEquals(List.of(eroded), result.getRegressions(), "the coverage-loss mutant is listed");
    }

    @Test
    void gateReadsOnlyTheTwoMaps() {
        // spec: P5.3#I3 — two equal maps gate the same way regardless of how the baseline object
        // was produced: the verdict depends only on the statuses, not on file layout or history.
        MutantKey stable = key("stable");
        MutantKey regressed = key("regressed");
        Map<MutantKey, MutantResult> current = Map.of(stable, killed(), regressed, survived());

        Baseline baselineA = Baseline.of(Map.of(stable, killed(), regressed, killed()));
        Baseline baselineB = Baseline.of(Map.of(stable, killed(), regressed, killed()));

        RatchetResult fromA = RatchetGate.check(current, baselineA);
        RatchetResult fromB = RatchetGate.check(current, baselineB);

        assertEquals(fromA, fromB, "equal maps yield equal gate results");
    }
}

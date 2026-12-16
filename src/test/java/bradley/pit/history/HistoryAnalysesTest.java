/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for the P4.3 {@link HistoryAnalyses} surface — the stable-survivor ledger
 * (and each survivor's age) and per-operator yield — derived from {@code docs/history/contracts/P4.3.md}
 * and the S1 skeleton's public types only. Every test reaches {@link HistoryAnalyses#of}, which
 * the skeleton stubs with {@link UnsupportedOperationException}, so the whole class is red until
 * S5 lands. Each test names the contract row it encodes — {@code P4.3#O<n>} or {@code P4.3#I<n>} —
 * in its {@code spec:} line.
 */
class HistoryAnalysesTest {

    @TempDir Path tempDir;

    private static final String CONFIG_A = "config-hash-A";
    private static final String CONFIG_B = "config-hash-B";

    private static MutantKey key(String operator, String signature) {
        return MutantKey.of("hash", operator, signature);
    }

    private static MutantRef ref(String operator, String signature) {
        return MutantRef.of(
                key(operator, signature),
                MutantAddress.of(
                        "com.example.Foo", "run", "()I", 42, operator, 1));
    }

    private static IntroducedMutant nm(String operator, String signature, MutantStatus status) {
        return IntroducedMutant.of(
                ref(operator, signature),
                MutantResult.of(status, status == MutantStatus.KILLED ? "T" : null));
    }

    private static RunHeader header(String runId, String commit, String base, String configHash) {
        return RunHeader.of(runId, commit, base, configHash, 1, "bradley", 150L, "2026-12-10T14:03:22Z");
    }

    @Test
    void survivorAcrossThreeRunsIsStableSurvivorWithAgeThree() {
        // spec: P4.3#O2, P4.3#I2 — a mutant SURVIVED and un-transitioned across the last K runs,
        // K >= minRuns, is a stable survivor with age K. It is derived from the snapshots, never a
        // stored marker. Three runs with m1 SURVIVED throughout must yield it at minRuns=3 with
        // age 3 — not fewer.
        Path log = tempDir.resolve("stable.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(),
                List.of(nm("FW", "1", MutantStatus.SURVIVED)));
        DeltaLog.append(log, header("run-2", "c2", "c1", CONFIG_A), List.of(), List.of());
        DeltaLog.append(log, header("run-3", "c3", "c2", CONFIG_A), List.of(), List.of());

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));

        assertTrue(
                analyses.stableSurvivors(3).contains(ref("FW", "1")),
                "a mutant SURVIVED across three runs is a stable survivor at minRuns=3");
        assertEquals(
                Integer.valueOf(3),
                analyses.getSurvivorAge().get(key("FW", "1")),
                "its age is 3, the number of consecutive surviving runs");
    }

    @Test
    void killedTwiceThenSurvivedHasAgeOneNotThree() {
        // spec: P4.3#O3 — survivor age counts only the <em>consecutive</em> surviving runs; a
        // recent kill resets the count. KILLED -> KILLED -> SURVIVED across three runs gives age 1,
        // not 3: the two prior KILLED runs are not surviving runs.
        Path log = tempDir.resolve("reset.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(),
                List.of(nm("FW", "1", MutantStatus.KILLED)));
        DeltaLog.append(log, header("run-2", "c2", "c1", CONFIG_A), List.of(), List.of());
        DeltaLog.append(
                log,
                header("run-3", "c3", "c2", CONFIG_A),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("FW", "1"), null)),
                List.of());

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));

        assertEquals(
                Integer.valueOf(1),
                analyses.getSurvivorAge().get(key("FW", "1")),
                "age is 1, only the single consecutive SURVIVED run, not the two prior KILLED runs");
    }

    @Test
    void operatorYieldCountsProducedAndSurvived() {
        // spec: P4.3#O4 — per operator, produced is how many mutants it produced and survived is
        // how many of those are SURVIVED; yield (survived/produced) is the pruning signal. An
        // operator with 10 produced / 8 survived yields 0.8, one with 10/2 yields 0.2 — the
        // denominator must be produced, not the survivor count alone.
        //
        // Ground truth: FIELD_WRITES introduces a0..a9 (8 SURVIVED, 2 KILLED); REMOVE_CONDITIONAL
        // introduces b0..b9 (2 SURVIVED, 8 KILLED). The per-mutant status is the wire-format gap
        // noted in HistoryStoreTest: the baseline {"new":[...]} record carries no status, so the
        // survived/killed split must be recovered by a loader that persists new-mutant status.
        Path log = tempDir.resolve("yield.jsonl");
        DeltaLog.append(
                log,
                header("run-1", "c1", "c0", CONFIG_A),
                List.of(),
                mutants("bradley.FIELD_WRITES", "a", 10, 0, 8));
        DeltaLog.append(
                log,
                header("run-2", "c2", "c1", CONFIG_A),
                List.of(),
                mutants("bradley.REMOVE_CONDITIONAL", "b", 10, 100, 2));

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));

        assertEquals(
                OperatorYield.of(10, 8),
                analyses.operatorYield().get("bradley.FIELD_WRITES"),
                "FIELD_WRITES produced 10 and 8 survived");
        assertEquals(
                OperatorYield.of(10, 2),
                analyses.operatorYield().get("bradley.REMOVE_CONDITIONAL"),
                "REMOVE_CONDITIONAL produced 10 and 2 survived");
    }

    @Test
    void survivorAgeOmitsMutantsThatAreNotSurviving() {
        // spec: P4.3#Failure behaviour — survivorAge omits mutants that are not currently
        // surviving; a killed mutant has no debt age and must not appear in the map.
        Path log = tempDir.resolve("omit.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(), List.of(nm("FW", "1", MutantStatus.SURVIVED), nm("FW", "2", MutantStatus.SURVIVED)));
        DeltaLog.append(
                log,
                header("run-2", "c2", "c1", CONFIG_A),
                List.of(Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED, ref("FW", "2"), "T")),
                List.of());

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));

        assertFalse(
                analyses.getSurvivorAge().containsKey(key("FW", "2")),
                "a killed mutant has no survivor age and is omitted");
    }

    @Test
    void rebaselineIsABoundaryNotMassTransitions() {
        // spec: P4.3#O5 — a re-baseline record (a config change) is a boundary, not mass
        // transitions; the post-baseline state must not read as K spurious transitions that
        // corrupt survivor age and yield. m1 is SURVIVED for one run under config A, then config B
        // re-baselines it (re-listing it as new); the boundary must reset its streak, so it is not
        // a stable survivor at minRuns=2 and its age does not span the boundary.
        //
        // AMBIGUITY: the wire format has no explicit re-baseline marker — the current writer emits
        // a re-baseline as a header whose configHash changed, followed by a {"new":[...]} of all
        // mutants. A loader must infer the boundary from the configHash change between headers (or
        // an explicit marker must be added in S5); treating that {"new":[...]} as transitions is
        // exactly the failure this test guards against.
        Path log = tempDir.resolve("rebaseline.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(),
                List.of(nm("FW", "1", MutantStatus.SURVIVED)));
        DeltaLog.append(
                log,
                header("run-2", "c2", "c1", CONFIG_B),
                List.of(),
                List.of(nm("FW", "1", MutantStatus.SURVIVED), nm("FW", "2", MutantStatus.SURVIVED)));

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));

        assertEquals(2, HistoryStore.load(log).getRuns().size(), "the re-baseline is one run, not K runs");
        assertFalse(
                analyses.stableSurvivors(2).contains(ref("FW", "1")),
                "the config boundary resets m1's streak; it is not a stable survivor at minRuns=2");
        assertTrue(
                analyses.getSurvivorAge().getOrDefault(key("FW", "1"), 0) <= 1,
                "m1's age does not span the re-baseline boundary");
    }

    // ===== Kill tests for the sort-chain REMOVE_CHAINED_CALL survivors =====

    @Test
    void stableSurvivorsAreSortedByHashThenOperatorThenDelta() {
        // spec: P4.3#I3 — stableSurvivors:41,42 (REMOVE_CHAINED_CALL) — the sort chain
        // .thenComparing(operatorId).thenComparing(deltaSignature). Kill: three survivors with
        // the same hash, different operators and deltas — the sort order must be
        // (hash, operator, delta), not the insertion order.
        Path log = tempDir.resolve("sort-order.jsonl");
        // Three survivors, same hash ("hash"), different operators and deltas.
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(),
                List.of(
                        nm("bradley.FIELD_WRITES", "c", MutantStatus.SURVIVED),
                        nm("bradley.REMOVE_CONDITIONAL", "b", MutantStatus.SURVIVED),
                        nm("bradley.AVOID_NULLS", "a", MutantStatus.SURVIVED)));
        DeltaLog.append(log, header("run-2", "c2", "c1", CONFIG_A), List.of(), List.of());
        DeltaLog.append(log, header("run-3", "c3", "c2", CONFIG_A), List.of(), List.of());

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));
        List<MutantRef> survivors = analyses.stableSurvivors(2);

        // The sort must be (hash, operator, delta). All three have the same hash ("hash"),
        // so the operator breaks the tie: "bradley.AVOID_NULLS" < "bradley.FIELD_WRITES" <
        // "bradley.REMOVE_CONDITIONAL" (lexicographic).
        assertEquals(3, survivors.size(), "three stable survivors");
        assertEquals("bradley.AVOID_NULLS", survivors.get(0).getKey().getOperatorId(),
                "AVOvoid_NULLS sorts first (lexicographic operator order)");
        assertEquals("bradley.FIELD_WRITES", survivors.get(1).getKey().getOperatorId(),
                "FIELD_WRITES sorts second");
        assertEquals("bradley.REMOVE_CONDITIONAL", survivors.get(2).getKey().getOperatorId(),
                "REMOVE_CONDITIONAL sorts third");
    }

    @Test
    void stableSurvivorsAreSortedByDeltaWhenOperatorTies() {
        // spec: P4.3#I3 — the delta tie-break: two survivors with the same hash AND operator
        // are sorted by their delta signature. Kill: the second .thenComparing(deltaSignature)
        // in the sort chain.
        Path log = tempDir.resolve("delta-tiebreak.jsonl");
        // Two survivors, same hash, same operator, different deltas.
        DeltaLog.append(log, header("run-1", "c1", "c0", CONFIG_A), List.of(),
                List.of(
                        nm("bradley.FIELD_WRITES", "20", MutantStatus.SURVIVED),
                        nm("bradley.FIELD_WRITES", "10", MutantStatus.SURVIVED)));
        DeltaLog.append(log, header("run-2", "c2", "c1", CONFIG_A), List.of(), List.of());

        HistoryAnalyses analyses = HistoryAnalyses.of(HistoryStore.load(log));
        List<MutantRef> survivors = analyses.stableSurvivors(2);

        // The sort must break the operator tie by delta: "10" < "20" (lexicographic).
        assertEquals(2, survivors.size(), "two stable survivors");
        assertEquals("10", survivors.get(0).getKey().getDeltaSignature(),
                "delta 10 sorts before delta 20");
        assertEquals("20", survivors.get(1).getKey().getDeltaSignature(),
                "delta 20 sorts after delta 10");
    }

    private static List<IntroducedMutant> mutants(
            String operator, String prefix, int count, int line, int survived) {
        List<IntroducedMutant> refs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            MutantStatus status = i < survived ? MutantStatus.SURVIVED : MutantStatus.KILLED;
            refs.add(
                    IntroducedMutant.of(
                            MutantRef.of(
                                    key(operator, prefix + i),
                                    MutantAddress.of("com.example.Foo", "run", "()I", line + i, operator, 0)),
                            MutantResult.of(status, status == MutantStatus.KILLED ? "T" : null)));
        }
        return refs;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for {@link BaselineDiff}, derived from {@code docs/history/contracts/P5.3.md} and
 * the S1 skeleton's public types only. The skeleton's {@code of()} and {@code state()} throw
 * {@link UnsupportedOperationException}, so every test here is red until S5 implements them — the
 * correct failure mode, not a missing symbol. Each test names the contract row it encodes —
 * {@code P5.3#O<n>} or {@code P5.3#I<n>} — in its {@code spec:} line.
 */
class BaselineDiffTest {

    private static MutantResult killed() {
        return MutantResult.of(MutantStatus.KILLED, "com.example.T");
    }

    private static MutantResult survived() {
        return MutantResult.of(MutantStatus.SURVIVED, null);
    }

    private static MutantKey key(String hash) {
        return MutantKey.of(hash, "bradley.FIELD_WRITES", "10");
    }

    @Test
    void onlyInCurrentIsNew() {
        // spec: P5.3#O1 — a mutant in the current map but not the baseline is NEW, never ABSENT:
        // the diff classifies against both maps, not just the baseline.
        MutantKey inCurrent = key("only-current");
        BaselineDiff diff = BaselineDiff.of(Map.of(inCurrent, killed()), Baseline.of(Map.of()));

        assertEquals(BaselineState.NEW, diff.state(inCurrent), "a mutant only in current is NEW");
    }

    @Test
    void sameStatusInBothIsUnchanged() {
        // spec: P5.3#O2 — a mutant present in both maps with the same status is UNCHANGED.
        MutantKey same = key("same-status");
        BaselineDiff diff =
                BaselineDiff.of(Map.of(same, killed()), Baseline.of(Map.of(same, killed())));

        assertEquals(BaselineState.UNCHANGED, diff.state(same),
                "equal statuses in both maps are UNCHANGED");
    }

    @Test
    void differentStatusIsUpdated() {
        // spec: P5.3#O2, P5.3#O3 — a status change is UPDATED, not UNCHANGED: equality of the
        // classification is by (key, status) pair, so KILLED-then-SURVIVED is a change.
        MutantKey changed = key("killed-then-survived");
        BaselineDiff diff = BaselineDiff.of(
                Map.of(changed, survived()), Baseline.of(Map.of(changed, killed())));

        assertEquals(BaselineState.UPDATED, diff.state(changed),
                "a status change in both maps is UPDATED, not UNCHANGED");
    }

    @Test
    void updatedInEitherDirectionIsUpdated() {
        // spec: P5.3#O3 — BaselineState.UPDATED marks a change in either direction; the state
        // itself does not carry the direction (the gate, which reads both maps, distinguishes
        // KILLED->SURVIVED from SURVIVED->KILLED — see RatchetGateTest).
        MutantKey forward = key("killed-to-survived");
        MutantKey backward = key("survived-to-killed");

        BaselineDiff forwardDiff = BaselineDiff.of(
                Map.of(forward, survived()), Baseline.of(Map.of(forward, killed())));
        BaselineDiff backwardDiff = BaselineDiff.of(
                Map.of(backward, killed()), Baseline.of(Map.of(backward, survived())));

        assertEquals(BaselineState.UPDATED, forwardDiff.state(forward), "KILLED->SURVIVED is UPDATED");
        assertEquals(BaselineState.UPDATED, backwardDiff.state(backward), "SURVIVED->KILLED is UPDATED");
    }

    @Test
    void onlyInBaselineIsAbsent() {
        // spec: P5.3#O4 — a mutant in the baseline but not the current map is ABSENT, not NEW and
        // not a phantom of the current run.
        MutantKey inBaseline = key("only-baseline");
        BaselineDiff diff = BaselineDiff.of(Map.of(), Baseline.of(Map.of(inBaseline, killed())));

        assertEquals(BaselineState.ABSENT, diff.state(inBaseline), "a mutant only in baseline is ABSENT");
    }

    @Test
    void diffIsTotalOverTheUnion() {
        // spec: P5.3#I2 — every key present in either map has exactly one state, covering all four
        // of NEW / UNCHANGED / UPDATED / ABSENT: no key in the union is silently unclassified.
        MutantKey newMutant = key("new");
        MutantKey unchangedMutant = key("unchanged");
        MutantKey updatedMutant = key("updated");
        MutantKey absentMutant = key("absent");

        Map<MutantKey, MutantResult> current = Map.of(
                newMutant, survived(),
                unchangedMutant, killed(),
                updatedMutant, survived());
        Baseline baseline = Baseline.of(Map.of(
                unchangedMutant, killed(),
                updatedMutant, killed(),
                absentMutant, killed()));

        BaselineDiff diff = BaselineDiff.of(current, baseline);

        assertEquals(BaselineState.NEW, diff.state(newMutant));
        assertEquals(BaselineState.UNCHANGED, diff.state(unchangedMutant));
        assertEquals(BaselineState.UPDATED, diff.state(updatedMutant));
        assertEquals(BaselineState.ABSENT, diff.state(absentMutant));
        for (MutantKey k : new MutantKey[] {newMutant, unchangedMutant, updatedMutant, absentMutant}) {
            assertNotNull(diff.state(k), "every key in the union has a non-null state");
        }
    }

    @Test
    void stateForKeyInNeitherMapFailsLoudly() {
        // spec: P5.3 Failure behaviour — a key in neither map is not part of the diff, so state()
        // must fail loudly rather than silently report ABSENT.
        MutantKey known = key("known");
        MutantKey unknown = key("unknown");
        BaselineDiff diff = BaselineDiff.of(Map.of(known, killed()), Baseline.of(Map.of()));

        assertThrows(IllegalArgumentException.class, () -> diff.state(unknown),
                "a key in neither map must be rejected, not silently ABSENT");
    }
}

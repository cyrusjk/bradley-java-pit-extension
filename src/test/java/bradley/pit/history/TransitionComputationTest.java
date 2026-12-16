/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P4.2 transition-computation contract, derived from
 * {@code docs/history/contracts/P4.2.md} and the S1 skeleton's public types only. Every test calls
 * {@link TransitionComputation#compute}, which the S1 skeleton stubs with
 * {@link UnsupportedOperationException} — so the whole class is red until S5 lands. Each test
 * names the contract row it encodes — {@code P4.2#O<n>} or {@code P4.2#I<n>} — in its
 * {@code spec:} line.
 */
class TransitionComputationTest {

    private static final String CONFIG_A = "config-hash-A";
    private static final String CONFIG_B = "config-hash-B";
    private static final String TEST_A = "com.example.TestA";
    private static final String TEST_B = "com.example.TestB";

    private static MutantKey key(String signature) {
        return MutantKey.of("hash", "bradley.FIELD_WRITES", signature);
    }

    private static MutantAddress address() {
        return MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1);
    }

    private static MutantRef ref(String signature) {
        return MutantRef.of(key(signature), address());
    }

    private static Map<MutantKey, MutantAddress> addresses(String... signatures) {
        Map<MutantKey, MutantAddress> result = new HashMap<>();
        for (String signature : signatures) {
            result.put(key(signature), address());
        }
        return result;
    }

    private static Map<MutantKey, MutantRef> previousRefs(String... signatures) {
        Map<MutantKey, MutantRef> result = new HashMap<>();
        for (String signature : signatures) {
            result.put(key(signature), ref(signature));
        }
        return result;
    }

    @Test
    void oneFlipPlusUnchangedMutantsYieldsExactlyOneTransition() {
        // spec: P4.2#O1 — a single KILLED -> SURVIVED flip with several otherwise-unchanged
        // mutants emits exactly one transition recording (KILLED, SURVIVED); the unchanged
        // mutants must not leak in as noise.
        Map<MutantKey, MutantResult> previous =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("12"), MutantResult.of(MutantStatus.NO_COVERAGE, null));
        Map<MutantKey, MutantResult> current =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("12"), MutantResult.of(MutantStatus.NO_COVERAGE, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10", "11", "12"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "exactly one transition");
        Transition t = delta.getTransitions().get(0);
        assertEquals(MutantStatus.KILLED, t.from());
        assertEquals(MutantStatus.SURVIVED, t.to());
        assertEquals(key("10"), t.getMutant().getKey());
        assertTrue(delta.getNewMutants().isEmpty(), "no new mutants");
    }

    @Test
    void identicalMapsAndEqualConfigYieldsEmptyDelta() {
        // spec: P4.2#O2 — two identical state maps with an equal configHash produce an empty
        // delta: no transitions and no new mutants.
        Map<MutantKey, MutantResult> state =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, state, state, addresses("10", "11"), Map.of());

        assertFalse(delta.isRebaseline(), "a delta, not a re-baseline");
        assertTrue(delta.getTransitions().isEmpty(), "no transitions");
        assertTrue(delta.getNewMutants().isEmpty(), "no new mutants");
    }

    @Test
    void differingConfigHashYieldsRebaselineNotTransitions() {
        // spec: P4.2#O3, P4.2#I3 — when the configHash differs the result is a re-baseline with
        // a non-empty reason and zero transitions, never a status diff across the change.
        Map<MutantKey, MutantResult> state =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_B, state, state, addresses("10"), Map.of());

        assertTrue(delta.isRebaseline(), "config change is a re-baseline");
        assertNotNull(delta.reason(), "a re-baseline carries a reason");
        assertFalse(delta.reason().isEmpty(), "the reason is non-empty");
        assertTrue(delta.getTransitions().isEmpty(), "zero transitions");
    }

    @Test
    void killingTestSwapYieldsKilledToKilledTransitionNamingNewTest() {
        // spec: P4.2#O4 — a mutant KILLED by A that becomes KILLED by B emits one KILLED ->
        // KILLED transition whose killingTest is B, so the swap is not invisible.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A));
        Map<MutantKey, MutantResult> current =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_B));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "exactly one transition");
        Transition t = delta.getTransitions().get(0);
        assertEquals(MutantStatus.KILLED, t.from());
        assertEquals(MutantStatus.KILLED, t.to());
        assertEquals(TEST_B, t.killingTest(), "names the new killing test B");
    }

    @Test
    void mutantOnlyInCurrentIsNewNotATransition() {
        // spec: P4.2#O5 — a mutant present in current but absent in previous is reported as a new
        // mutant, never as a transition from a fabricated previous status.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A));
        Map<MutantKey, MutantResult> current =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10", "11"), Map.of());

        assertTrue(delta.getTransitions().isEmpty(), "no transitions");
        assertEquals(
                List.of(IntroducedMutant.of(ref("11"), MutantResult.of(MutantStatus.SURVIVED, null))),
                delta.getNewMutants(),
                "the new mutant is reported once");
    }

    @Test
    void unchangedMutantIsNotReemitted() {
        // spec: P4.2#O6 — a mutant whose status is unchanged produces neither a transition nor a
        // new-mutant entry; only the changed mutant appears.
        Map<MutantKey, MutantResult> previous =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantResult> current =
                Map.of(
                        key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10", "11"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "only the changed mutant transitions");
        assertEquals(key("10"), delta.getTransitions().get(0).getMutant().getKey());
        assertTrue(delta.getNewMutants().isEmpty(), "the unchanged mutant is not a new mutant");
    }

    @Test
    void anyStatusChangeIsFirstClass() {
        // spec: P4.2#I1 — no status is privileged: a change into or out of a broken-run status
        // (MEMORY_ERROR, TIMED_OUT, NON_VIABLE, RUN_ERROR, NO_COVERAGE, UNSTABLE_KILL) is a
        // transition. KILLED -> MEMORY_ERROR is exercised here.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A));
        Map<MutantKey, MutantResult> current =
                Map.of(key("10"), MutantResult.of(MutantStatus.MEMORY_ERROR, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "exactly one transition");
        assertEquals(MutantStatus.KILLED, delta.getTransitions().get(0).from());
        assertEquals(MutantStatus.MEMORY_ERROR, delta.getTransitions().get(0).to());
    }

    @Test
    void mutantOnlyInPreviousIsRemoved() {
        // spec: P4.2#O7 — a mutant present in previous but absent in current is a removal, reported so
        // the reconstructed state shrinks; it is neither a transition nor a new mutant.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, TEST_A));
        Map<MutantKey, MutantResult> current = Map.of();

        RunDelta delta =
                TransitionComputation.compute(CONFIG_A, CONFIG_A, previous, current, addresses(), previousRefs("10"));

        assertTrue(delta.getTransitions().isEmpty(), "no transition");
        assertTrue(delta.getNewMutants().isEmpty(), "no new mutant");
        assertEquals(
                List.of(RemovedMutant.of(ref("10"), MutantResult.of(MutantStatus.KILLED, TEST_A))),
                delta.getRemoved(),
                "the removed mutant is reported with its last result");
    }

    @Test
    void nonKilledToStateHasNullKillingTest() {
        // spec: P4.2#I4 — the killing test is present iff the current status is KILLED; a
        // SURVIVED -> TIMED_OUT transition carries a null killing test.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantResult> current =
                Map.of(key("10"), MutantResult.of(MutantStatus.TIMED_OUT, null));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "exactly one transition");
        assertEquals(MutantStatus.TIMED_OUT, delta.getTransitions().get(0).to());
        assertNull(delta.getTransitions().get(0).killingTest(), "no killing test for a non-KILLED to");
    }

    @Test
    void levelOnlyChangeIsATransitionNotSilentlyDropped() {
        // spec: P7.1#O8 — a mutant whose status is unchanged but whose level changed (a covering
        // test gained @Stake(IGNORABLE)) is still a transition, so a reconstructed snapshot excludes
        // it from the score exactly as the live run did.
        Map<MutantKey, MutantResult> previous =
                Map.of(key("10"), MutantResult.of(MutantStatus.SURVIVED, null, StakeLevel.NORMAL));
        Map<MutantKey, MutantResult> current =
                Map.of(key("10"), MutantResult.of(MutantStatus.SURVIVED, null, StakeLevel.IGNORABLE));

        RunDelta delta =
                TransitionComputation.compute(
                        CONFIG_A, CONFIG_A, previous, current, addresses("10"), Map.of());

        assertEquals(1, delta.getTransitions().size(), "the level change is one transition");
        Transition t = delta.getTransitions().get(0);
        assertEquals(MutantStatus.SURVIVED, t.from());
        assertEquals(MutantStatus.SURVIVED, t.to());
        assertEquals(StakeLevel.IGNORABLE, t.getLevel(), "the new level is carried");
    }
}

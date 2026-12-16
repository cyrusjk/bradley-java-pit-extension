/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P4.1 delta-log value objects, derived from
 * {@code docs/history/contracts/P4.1.md} and the S1 skeleton's public types only. These round-trip the
 * already-implemented value types and are green from the start; the append tests live in
 * {@link DeltaLogAppendTest} and stay red until S5 lands. Each test names the contract row it
 * encodes — {@code P4.1#O<n>} or {@code P4.1#I<n>} — in its {@code spec:} line.
 */
class HistoryValueObjectsTest {

    private static MutantRef mutant(String className, int line, int ordinal) {
        return MutantRef.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"),
                MutantAddress.of(className, "run", "()I", line, "bradley.FIELD_WRITES", ordinal));
    }

    @Test
    void runHeaderRoundTripsAccessorsAndEquality() {
        // spec: P4.1#I3, P4.1#I5 — the header is the run's metadata written once at the head of the
        // run's records: it carries the enforced configHash (I3) and the commit/baseCommit pairing
        // that orders runs (I5). Every accessor returns the value given to {@code of}, and two
        // headers built from the same values are equal with equal hash codes.
        RunHeader header =
                RunHeader.of("run-1", "abc123", "def456", "config-hash-1", 1, "bradley",
                        150L, "2026-12-10T14:03:22Z");

        assertEquals("run-1", header.getRunId());
        assertEquals("abc123", header.getCommit());
        assertEquals("def456", header.baseCommit());
        assertEquals("config-hash-1", header.getConfigHash());
        assertEquals(1, header.getSchema());
        assertEquals("bradley", header.getTool());
        assertEquals(150L, header.getDurationMs());
        assertEquals("2026-12-10T14:03:22Z", header.getTimestamp());

        RunHeader same =
                RunHeader.of("run-1", "abc123", "def456", "config-hash-1", 1, "bradley",
                        150L, "2026-12-10T14:03:22Z");
        assertEquals(header, same, "headers built from equal values are equal");
        assertEquals(header.hashCode(), same.hashCode(), "equal headers share a hash code");

        RunHeader different =
                RunHeader.of("run-2", "abc123", "def456", "config-hash-1", 1, "bradley",
                        150L, "2026-12-10T14:03:22Z");
        assertNotEquals(header, different, "a differing runId makes headers unequal");
    }

    @Test
    void mutantRefCarriesKeyAndAddress() {
        // spec: P4.1#I4 — every mutant reference carries both its P3.1 key (refactor-stable
        // identity) and its address (navigable location). The key is authoritative for identity; the
        // address is a snapshot that may go stale. Both must round-trip and take part in equality.
        MutantKey key = MutantKey.of("hash", "bradley.FIELD_WRITES", "10");
        MutantAddress address =
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1);
        MutantRef ref = MutantRef.of(key, address);

        assertEquals(key, ref.getKey(), "the key round-trips");
        assertEquals(address, ref.getAddress(), "the address round-trips");

        MutantRef same = MutantRef.of(key, address);
        assertEquals(ref, same, "refs built from the same key and address are equal");
        assertEquals(ref.hashCode(), same.hashCode(), "equal refs share a hash code");

        MutantRef otherKey =
                MutantRef.of(MutantKey.of("other", "bradley.FIELD_WRITES", "10"), address);
        assertNotEquals(ref, otherKey, "a different key makes refs unequal");
    }

    @Test
    void transitionRoundTripsIncludingNullKillingTest() {
        // spec: P4.1#O6, P4.1#O3 — a transition whose {@code to} is not KILLED carries no killing
        // test: {@code killingTest} is null (O6), not the empty string, and still round-trips. A
        // KILLED->SURVIVED flip (O3) preserves the from/to pair and the mutant.
        MutantRef ref = mutant("com.example.Foo", 42, 1);

        Transition eroded = Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref, null);
        assertEquals(MutantStatus.KILLED, eroded.from());
        assertEquals(MutantStatus.SURVIVED, eroded.to());
        assertEquals(ref, eroded.getMutant());
        assertNull(eroded.killingTest(), "a non-KILLED to-state has no killing test");

        Transition same = Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref, null);
        assertEquals(eroded, same, "transitions built from equal values are equal");
        assertEquals(eroded.hashCode(), same.hashCode(), "equal transitions share a hash code");

        Transition killed =
                Transition.of(MutantStatus.KILLED, MutantStatus.KILLED, ref, "com.example.Test");
        assertEquals("com.example.Test", killed.killingTest(), "a KILLED to-state carries the test");
        assertNotEquals(eroded, killed, "a killing test changes equality");
    }

    @Test
    void mutantStatusVocabularyIsComplete() {
        // spec: the full mutant-status vocabulary is first-class — every status is a transition
        // worth recording, none is infra noise — and is exactly the nine named statuses.
        assertArrayEquals(
                new MutantStatus[] {
                    MutantStatus.KILLED,
                    MutantStatus.SURVIVED,
                    MutantStatus.EQUIVALENT,
                    MutantStatus.NO_COVERAGE,
                    MutantStatus.TIMED_OUT,
                    MutantStatus.MEMORY_ERROR,
                    MutantStatus.NON_VIABLE,
                    MutantStatus.RUN_ERROR,
                    MutantStatus.UNSTABLE_KILL
                },
                MutantStatus.values(),
                "exactly nine statuses, in declaration order");
    }

    @Test
    void operatorYieldRoundTripsTheCountPair() {
        // spec: P4.3#O4 — the yield is survived/produced over the operator's recorded mutants; the
        // raw count pair must round-trip through {@code of}, or a pruning decision reads wrong counts.
        OperatorYield yield = OperatorYield.of(10, 8);

        assertEquals(10, yield.getProduced());
        assertEquals(8, yield.getSurvived());

        OperatorYield same = OperatorYield.of(10, 8);
        assertEquals(yield, same, "yields built from equal counts are equal");
        OperatorYield different = OperatorYield.of(10, 2);
        assertNotEquals(yield, different, "a differing survivor count changes the yield");
    }

    @Test
    void survivalRateRoundTripsCountsAndRatio() {
        // spec: P4.4#O3 — the (class, operator) cell is survived/(killed+survived); the counts and
        // ratio must round-trip through {@code of}, or the matrix cell reads the wrong percentage.
        SurvivalRate rate = SurvivalRate.of(7, 3);

        assertEquals(7, rate.getKilled());
        assertEquals(3, rate.getSurvived());
        assertEquals(0.3, rate.getRatio(), 1e-9, "ratio is survived / (killed + survived)");
    }

    @Test
    void mutantResultRoundTripsStatusAndKillingTest() {
        // spec: P4.1#O6 — a result carries its status and, when killed, the killing test; both
        // must round-trip, and a null killing test must stay null rather than read back as "".
        MutantResult killed = MutantResult.of(MutantStatus.KILLED, "com.example.Test");
        assertEquals(MutantStatus.KILLED, killed.getStatus());
        assertEquals("com.example.Test", killed.killingTest());

        MutantResult survived = MutantResult.of(MutantStatus.SURVIVED, null);
        assertEquals(MutantStatus.SURVIVED, survived.getStatus());
        assertNull(survived.killingTest(), "a non-KILLED result has no killing test");

        assertNotEquals(killed, survived, "a differing status and killing test change the result");
    }

    @Test
    void runSnapshotCarriesHeaderAndResults() {
        // spec: P4.3#I1 — reconstruction is lossless: the snapshot reproduces the header and the
        // mutant→result map it was built from, nothing dropped or defaulted.
        RunHeader header = RunHeader.of("run-1", "abc", "def", "cfg", 1, "bradley", 150L, "2026-12-10T14:03:22Z");
        MutantResult result = MutantResult.of(MutantStatus.KILLED, "com.example.Test");
        java.util.Map<MutantKey, MutantResult> results = java.util.Map.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"), result);
        RunSnapshot snapshot = new RunSnapshot(header, results);

        assertEquals(header, snapshot.getHeader());
        assertEquals(results, snapshot.getResults());
    }

    @Test
    void rebaselinePutsEveryMutantInNewNotRemoved() {
        // spec: P4.2#O3 — a re-baseline carries every current mutant as NEW (not removed, not a
        // transition): the config changed, so each mutant is "introduced by this run", never a
        // mass-removal. Swapping new/removed would silently drop the whole population on replay.
        IntroducedMutant m = IntroducedMutant.of(
                mutant("com.example.Foo", 42, 1), MutantResult.of(MutantStatus.SURVIVED, null));
        RunDelta delta = RunDelta.rebaseline("config changed", List.of(m));

        assertTrue(delta.isRebaseline(), "a re-baseline is flagged");
        assertEquals("config changed", delta.reason());
        assertEquals(List.of(m), delta.getNewMutants(), "every mutant is new, not removed");
        assertTrue(delta.getRemoved().isEmpty(), "a re-baseline removes nothing");
        assertTrue(delta.getTransitions().isEmpty(), "a re-baseline has no transitions");
    }
}

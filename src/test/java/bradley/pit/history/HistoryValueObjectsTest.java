/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P4.1 delta-log value objects, derived from
 * {@code docs/contracts/P4.1.md} and the S1 skeleton's public types only. These round-trip the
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
                RunHeader.of("run-1", "abc123", "def456", "config-hash-1", 1, "bradley");

        assertEquals("run-1", header.runId());
        assertEquals("abc123", header.commit());
        assertEquals("def456", header.baseCommit());
        assertEquals("config-hash-1", header.configHash());
        assertEquals(1, header.schema());
        assertEquals("bradley", header.tool());

        RunHeader same =
                RunHeader.of("run-1", "abc123", "def456", "config-hash-1", 1, "bradley");
        assertEquals(header, same, "headers built from equal values are equal");
        assertEquals(header.hashCode(), same.hashCode(), "equal headers share a hash code");

        RunHeader different =
                RunHeader.of("run-2", "abc123", "def456", "config-hash-1", 1, "bradley");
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

        assertEquals(key, ref.key(), "the key round-trips");
        assertEquals(address, ref.address(), "the address round-trips");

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
        assertEquals(ref, eroded.mutant());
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
        // worth recording, none is infra noise — and is exactly the eight named statuses.
        assertArrayEquals(
                new MutantStatus[] {
                    MutantStatus.KILLED,
                    MutantStatus.SURVIVED,
                    MutantStatus.NO_COVERAGE,
                    MutantStatus.TIMED_OUT,
                    MutantStatus.MEMORY_ERROR,
                    MutantStatus.NON_VIABLE,
                    MutantStatus.RUN_ERROR,
                    MutantStatus.UNSTABLE_KILL
                },
                MutantStatus.values(),
                "exactly eight statuses, in declaration order");
    }
}

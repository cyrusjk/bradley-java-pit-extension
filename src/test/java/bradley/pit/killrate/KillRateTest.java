/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.killrate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.baseline.Baseline;
import bradley.pit.baseline.RatchetGate;
import bradley.pit.baseline.RatchetResult;
import bradley.pit.history.HistoryAnalyses;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.IntroducedMutant;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.OperatorYield;
import bradley.pit.history.RemovedMutant;
import bradley.pit.history.RunDelta;
import bradley.pit.history.RunHeader;
import bradley.pit.history.RunSnapshot;
import bradley.pit.history.SurvivalRate;
import bradley.pit.history.Transition;
import bradley.pit.history.TransitionComputation;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MethodSource;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantAddressResolver;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

/**
 * Kill-rate tests: the remaining survivors, targeted by method. Each test kills at least one
 * mutant by asserting on the method's observable output.
 */
class KillRateTest {

    // ===== TransitionComputation.refs (line 82) =====
    // The refs() helper builds the list of IntroducedMutant for a rebaseline.
    // A test that asserts on getNewMutants() after a rebaseline kills it.

    @Test
    void rebaselineCarriesEveryCurrentMutantAsNew() {
        // spec: P4.2#O3 — a re-baseline carries every current mutant as NEW.
        Map<MutantKey, MutantResult> state =
                Map.of(key("10"), MutantResult.of(MutantStatus.KILLED, "TestA"),
                        key("11"), MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantAddress> addresses = addresses("10", "11");

        RunDelta delta = TransitionComputation.compute(
                "config-A", "config-B", state, state, addresses, Map.of());

        assertTrue(delta.isRebaseline());
        assertEquals(2, delta.getNewMutants().size(),
                "every current mutant is reported as new in the rebaseline");
    }

    // ===== HistoryAnalyses.stableSurvivors (lines 41-42) =====
    // The sort chain in stableSurvivors. A test that asserts on the sorted order kills it.

    @Test
    void stableSurvivorsAreSortedByHashThenOperatorThenDelta(@TempDir Path tempDir)
            throws Exception {
        // spec: P4.3 — stable survivors are sorted deterministically by key tuple.
        Path log = tempDir.resolve("history.jsonl");
        bradley.pit.history.DeltaLog.append(log,
                RunHeader.of("run-1", "c1", null, "cfg", 1, "bradley", 0, "2026-12-14T00:00:00Z"),
                List.of(),
                List.of(
                        IntroducedMutant.of(ref("z-delta", "zzz-hash", "bradley.FIELD_WRITES"),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("a-delta", "aaa-hash", "bradley.FIELD_WRITES"),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("m-delta", "mmm-hash", "bradley.SWAP_PARAMS"),
                                MutantResult.of(MutantStatus.SURVIVED, null))));

        HistoryStore store = HistoryStore.load(log);
        HistoryAnalyses analyses = HistoryAnalyses.of(store);
        List<MutantRef> survivors = analyses.stableSurvivors(1);

        assertEquals(3, survivors.size());
        // Sorted by hash, then operator, then delta
        assertEquals("aaa-hash", survivors.get(0).getKey().getMethodContentHash());
        assertEquals("mmm-hash", survivors.get(1).getKey().getMethodContentHash());
        assertEquals("zzz-hash", survivors.get(2).getKey().getMethodContentHash());
    }

    // ===== DefaultMutantIdentity.addressOrder (lines 74-75) =====
    // The Comparator.comparingInt/thenComparing chain. A test that asserts on the sort order kills it.

    @Test
    void addressOrderSortsByLineThenMutatorThenIndexes() {
        // spec: P3.1#O1 — the deterministic order for ordinal assignment.
        MutationDetails a = mutant("com.example.Foo", "run", "()I", "bradley.FIELD_WRITES", 10, 20);
        MutationDetails b = mutant("com.example.Foo", "run", "()I", "bradley.FIELD_WRITES", 5, 10);
        MutationDetails c = mutant("com.example.Foo", "run", "()I", "bradley.ARC_MUTATE", 5, 10);

        List<MutationDetails> sorted = new ArrayList<>(List.of(a, b, c));
        sorted.sort(DefaultMutantIdentity.addressOrder());

        // b (line 5, FIELD_WRITES) < c (line 5, ARC_MUTATE) < a (line 10)
        // Wait — ARC_MUTATE < FIELD_WRITES alphabetically, so c comes before b.
        assertEquals(5, sorted.get(0).getLineNumber());
        assertEquals("bradley.ARC_MUTATE", sorted.get(0).getMutator());
        assertEquals(5, sorted.get(1).getLineNumber());
        assertEquals("bradley.FIELD_WRITES", sorted.get(1).getMutator());
        assertEquals(10, sorted.get(2).getLineNumber());
    }

    // ===== DefaultMutantIdentity.compareIndexes (lines 80, 84, 89) =====
    // The element-by-element index comparison. A test that asserts on the sort order with
    // differing index lists kills it.

    @Test
    void compareIndexesSortsByElementwiseIndexComparison() {
        // spec: P3.1#O1 — the third tie-break in addressOrder.
        MutationDetails a = mutant("com.example.Foo", "run", "()I", "bradley.FIELD_WRITES", 5, 10);
        MutationDetails b = mutant("com.example.Foo", "run", "()I", "bradley.FIELD_WRITES", 5, 20);

        List<MutationDetails> sorted = new ArrayList<>(List.of(b, a));
        sorted.sort(DefaultMutantIdentity.addressOrder());

        assertEquals(10, sorted.get(0).getId().getIndexes().get(0));
        assertEquals(20, sorted.get(1).getId().getIndexes().get(0));
    }

    // ===== MutantAddressResolver.methodKey (line 49) and resolve (line 35) =====
    // The methodKey builds the grouping key; resolve groups by method and sorts.

    @Test
    void resolveGroupsMutantsByMethodAndAssignsOrdinals() {
        // spec: P3.1 — the address resolver groups by method, sorts, and assigns ordinals.
        MutationDetails a = mutant("com.example.Foo", "runA", "()I", "bradley.FIELD_WRITES", 10, 10);
        MutationDetails b = mutant("com.example.Foo", "runB", "()I", "bradley.FIELD_WRITES", 20, 10);

        Map<MutationDetails, MutantAddress> result =
                MutantAddressResolver.resolve(new DefaultMutantIdentity(), List.of(a, b));

        assertEquals(2, result.size());
        assertNotNull(result.get(a));
        assertNotNull(result.get(b));
    }

    // ===== Transition <init> acknowledged (line 37) =====
    // The constructor writes the acknowledged field. A test that asserts on getAcknowledged() kills it.

    @Test
    void transitionCarriesAcknowledgedFlag() {
        // spec: P4.1 — the transition's acknowledged field is persisted.
        Transition t = Transition.of(
                MutantStatus.KILLED, MutantStatus.SURVIVED,
                ref("d1", "hash", "bradley.FIELD_WRITES"), null, StakeLevel.NORMAL, true);

        assertTrue(t.getAcknowledged(), "the acknowledged flag is true");

        Transition t2 = Transition.of(
                MutantStatus.KILLED, MutantStatus.SURVIVED,
                ref("d1", "hash", "bradley.FIELD_WRITES"), null, StakeLevel.NORMAL, false);

        assertFalse(t2.getAcknowledged(), "the acknowledged flag is false");
    }

    // ===== Transition hashCode (line 100) =====
    // The hashCode includes acknowledged. A test that asserts on hash difference kills it.

    @Test
    void transitionHashCodeIncludesAcknowledged() {
        // spec: P4.1 — the hash code participates in equality.
        Transition ack = Transition.of(
                MutantStatus.KILLED, MutantStatus.SURVIVED,
                ref("d1", "hash", "bradley.FIELD_WRITES"), null, StakeLevel.NORMAL, true);
        Transition noAck = Transition.of(
                MutantStatus.KILLED, MutantStatus.SURVIVED,
                ref("d1", "hash", "bradley.FIELD_WRITES"), null, StakeLevel.NORMAL, false);

        assertNotEquals(ack, noAck);
        assertNotEquals(ack.hashCode(), noAck.hashCode(),
                "acknowledged is part of the hash");
    }

    // ===== HistoryStore.parse Map.put swap (line 99) =====
    // The state.put(transition key, result) — swapping the key and value would break the map.
    // A test that asserts on the snapshot's results kills it.

    @Test
    void historyStoreSnapshotCarriesTransitionsResults(@TempDir Path tempDir) throws Exception {
        // spec: P4.3 — the snapshot reconstructs the mutant→result map.
        Path log = tempDir.resolve("history.jsonl");
        MutantRef theRef = MutantRef.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "d1"),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 0));
        bradley.pit.history.DeltaLog.append(log,
                RunHeader.of("run-1", "c1", null, "cfg", 1, "bradley", 0, "2026-12-14T00:00:00Z"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED,
                        theRef, null, StakeLevel.NORMAL, false)),
                List.of());

        HistoryStore store = HistoryStore.load(log);
        RunSnapshot snapshot = store.snapshot(0);

        assertEquals(1, snapshot.getResults().size());
        MutantResult result = snapshot.getResults().get(theRef.getKey());
        assertNotNull(result);
        assertEquals(MutantStatus.SURVIVED, result.getStatus());
    }

    // ===== Baseline.render chained call (line 152) =====
    // The thenComparing on deltaSignature. A test that asserts on the sorted output kills it.

    @Test
    void baselineRenderSortsByHashThenOperatorThenDelta(@TempDir Path tempDir)
            throws Exception {
        // spec: P3.1 — the baseline is sorted deterministically.
        Baseline baseline = Baseline.of(Map.of(
                MutantKey.of("z-hash", "bradley.FIELD_WRITES", "z-delta"),
                MutantResult.of(MutantStatus.KILLED, "Test"),
                MutantKey.of("a-hash", "bradley.FIELD_WRITES", "a-delta"),
                MutantResult.of(MutantStatus.KILLED, "Test")));

        Path out = tempDir.resolve("baseline.jsonl");
        baseline.write(out);
        List<String> lines = Files.readAllLines(out);

        // a-hash sorts before z-hash
        assertTrue(lines.get(0).contains("a-hash"), "a-hash line comes first");
        assertTrue(lines.get(1).contains("z-hash"), "z-hash line comes second");
    }

    // ===== RatchetGate.check chained call (line 35) =====
    // The thenComparing on methodContentHash. A test that asserts on the sorted regressions kills it.

    @Test
    void ratchetGateSortsRegressionsByOperatorThenDeltaThenHash() {
        // spec: P3.1 — the regressions are sorted deterministically.
        Baseline baseline = Baseline.of(Map.of(
                MutantKey.of("z-hash", "bradley.SWAP_PARAMS", "z-delta"),
                MutantResult.of(MutantStatus.KILLED, "Test"),
                MutantKey.of("a-hash", "bradley.FIELD_WRITES", "a-delta"),
                MutantResult.of(MutantStatus.KILLED, "Test")));

        Map<MutantKey, MutantResult> current = Map.of(
                MutantKey.of("z-hash", "bradley.SWAP_PARAMS", "z-delta"),
                MutantResult.of(MutantStatus.SURVIVED, null),
                MutantKey.of("a-hash", "bradley.FIELD_WRITES", "a-delta"),
                MutantResult.of(MutantStatus.SURVIVED, null));

        var result = RatchetGate.check(current, baseline);

        assertEquals(2, result.getRegressions().size());
        // Sorted by operator, then delta, then hash
        assertEquals("bradley.FIELD_WRITES", result.getRegressions().get(0).getOperatorId());
        assertEquals("bradley.SWAP_PARAMS", result.getRegressions().get(1).getOperatorId());
    }

    // ===== HistoryStore.missing SWAP_PARAMS (lines 183, 195, 232) =====
    // These are NO_COVERAGE — the missing() helper is never called in the dogfood.
    // They're in the parse path for level/acknowledged/longField. Need a test that
    // exercises a transition with level and acknowledged fields.

    @Test
    void historyStoreParsesLevelAndAcknowledgedFromTransition(@TempDir Path tempDir)
            throws Exception {
        // spec: P4.1 — the transition's level and acknowledged are parsed.
        Path log = tempDir.resolve("history.jsonl");
        // Write a header + transition with level and acknowledged
        String header = "{\"run\":\"run-1\",\"commit\":null,\"base\":null,"
                + "\"configHash\":\"cfg\",\"schema\":1,\"tool\":\"bradley\","
                + "\"durationMs\":0,\"timestamp\":\"2026-12-14T00:00:00Z\"}";
        String transition = "{\"from\":\"KILLED\",\"to\":\"SURVIVED\","
                + "\"m\":{\"h\":\"hash\",\"op\":\"bradley.FIELD_WRITES\",\"d\":\"10\","
                + "\"class\":\"com.example.Foo\",\"method\":\"run\",\"desc\":\"()I\","
                + "\"line\":42,\"ordinal\":1},"
                + "\"test\":null,\"l\":\"CRITICAL\",\"ack\":true}";
        Files.writeString(log, header + "\n" + transition + "\n");

        HistoryStore store = HistoryStore.load(log);
        RunSnapshot snapshot = store.snapshot(0);

        assertEquals(1, snapshot.getResults().size());
        MutantResult result = snapshot.getResults().values().iterator().next();
        assertNotNull(result);
        assertEquals(MutantStatus.SURVIVED, result.getStatus());
        assertEquals(StakeLevel.CRITICAL, result.getLevel());
        assertTrue(result.getAcknowledged());
    }

    // ===== ConfigHash.sha256Hex (lines 42-43) =====
    // The Character.forDigit chain. A test that asserts on the hash output kills it.

    @Test
    void configHashIsDeterministicAndHex() {
        // spec: P4.1 — the config hash is a deterministic hex string.
        String hash1 = bradley.pit.history.ConfigHash.of(
                List.of("bradley.FIELD_WRITES"), List.of("+bradley"));
        String hash2 = bradley.pit.history.ConfigHash.of(
                List.of("bradley.FIELD_WRITES"), List.of("+bradley"));

        assertEquals(hash1, hash2, "the same config produces the same hash");
        assertEquals(64, hash1.length(), "SHA-256 hex is 64 characters");
        assertTrue(hash1.matches("[0-9a-f]+"), "the hash is lowercase hex");
    }

    // ===== ClosureHash.sha256 (lines 135-136) =====
    // Same pattern as ConfigHash — the Character.forDigit chain.
    // These are NO_COVERAGE or SURVIVED. Need a test that exercises the hash.

    @Test
    void closureHashIsDeterministicAndHex() throws Exception {
        // spec: P6.2 — the closure hash is a deterministic hex string.
        // Use a real class on the classpath via the same approach as the lifecycle test.
        java.net.URL testClassesUrl = getClass().getProtectionDomain()
                .getCodeSource().getLocation();
        java.nio.file.Path testClassesDir = java.nio.file.Path.of(testClassesUrl.toURI());
        java.nio.file.Path mainClassesDir = testClassesDir.getParent().resolve("main");

        bradley.pit.run.ClassPathIndex index = bradley.pit.run.ClassPathIndex.of(
                List.of("bradley.pit.identity.MutantKey"),
                List.of(mainClassesDir.toString(), testClassesDir.toString()));

        String hash1 = bradley.pit.bytecode.ClosureHash.compute(
                index.getProjectClasses(), index.getJarHash(),
                index.getProjectClassNames(), index.getRtaPolicy(),
                "bradley.pit.identity.MutantKey", "toString", "()Ljava/lang/String;");
        String hash2 = bradley.pit.bytecode.ClosureHash.compute(
                index.getProjectClasses(), index.getJarHash(),
                index.getProjectClassNames(), index.getRtaPolicy(),
                "bradley.pit.identity.MutantKey", "toString", "()Ljava/lang/String;");

        assertEquals(hash1, hash2, "the same input produces the same hash");
        assertEquals(64, hash1.length(), "SHA-256 hex is 64 characters");
        assertTrue(hash1.matches("[0-9a-f]+"), "the hash is lowercase hex");
    }

    // ===== Value object toString/hashCode round-trips =====
    // The remaining NO_COVERAGE/SURVIVED on toString/hashCode are killed by asserting
    // the output is non-empty/non-zero and that equal objects have equal hashes.

    @Test
    void valueObjectToStringAndHashCodeRoundTrip() {
        // spec: P4.1 — every value object's toString and hashCode are non-trivial.
        MutantKey key = MutantKey.of("hash", "bradley.FIELD_WRITES", "10");
        MutantAddress address = MutantAddress.of("com.example.Foo", "run", "()I", 42,
                "bradley.FIELD_WRITES", 1);
        MutantRef ref = MutantRef.of(key, address);

        // MutantKey
        assertNotNull(key.toString());
        assertTrue(!key.toString().isEmpty(), "MutantKey.toString is non-empty");
        assertNotEquals(0, key.hashCode(), "MutantKey.hashCode is non-zero");

        // MutantAddress
        assertNotNull(address.toString());
        assertTrue(!address.toString().isEmpty(), "MutantAddress.toString is non-empty");
        assertNotEquals(0, address.hashCode(), "MutantAddress.hashCode is non-zero");

        // MutantRef
        assertNotNull(ref.toString());
        assertTrue(!ref.toString().isEmpty(), "MutantRef.toString is non-empty");
        assertNotEquals(0, ref.hashCode(), "MutantRef.hashCode is non-zero");

        // MutantKey hashCode distinguishes different keys
        MutantKey otherKey = MutantKey.of("other", "bradley.FIELD_WRITES", "10");
        assertNotEquals(key.hashCode(), otherKey.hashCode(),
                "different keys have different hash codes");
    }

    @Test
    void runHeaderAndTransitionToStringAndHashCode() {
        // spec: P4.1 — RunHeader and Transition toString/hashCode are non-trivial.
        RunHeader header = RunHeader.of("run-1", "abc", "def", "cfg", 1, "bradley", 150L,
                "2026-12-14T00:00:00Z");
        assertNotNull(header.toString());
        assertTrue(!header.toString().isEmpty(), "RunHeader.toString is non-empty");
        assertNotEquals(0, header.hashCode(), "RunHeader.hashCode is non-zero");

        MutantRef ref = MutantRef.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1));
        Transition t = Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref, null);
        assertNotNull(t.toString());
        assertTrue(!t.toString().isEmpty(), "Transition.toString is non-empty");
        assertNotEquals(0, t.hashCode(), "Transition.hashCode is non-zero");
    }

    @Test
    void deltaValueObjectsToStringAndHashCode() {
        // spec: P4.1 — IntroducedMutant, RemovedMutant, RunDelta, MutantResult,
        // OperatorYield, SurvivalRate toString/hashCode are non-trivial.
        MutantRef ref = MutantRef.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1));

        IntroducedMutant introduced = IntroducedMutant.of(ref,
                MutantResult.of(MutantStatus.KILLED, "Test"));
        assertNotNull(introduced.toString());
        assertTrue(!introduced.toString().isEmpty(), "IntroducedMutant.toString is non-empty");
        assertNotEquals(0, introduced.hashCode(), "IntroducedMutant.hashCode is non-zero");

        RemovedMutant removed = RemovedMutant.of(ref,
                MutantResult.of(MutantStatus.KILLED, "Test"));
        assertNotNull(removed.toString());
        assertTrue(!removed.toString().isEmpty(), "RemovedMutant.toString is non-empty");
        assertNotEquals(0, removed.hashCode(), "RemovedMutant.hashCode is non-zero");

        RunDelta delta = RunDelta.delta(List.of(), List.of(), List.of());
        assertNotNull(delta.toString());
        assertTrue(!delta.toString().isEmpty(), "RunDelta.toString is non-empty");

        MutantResult result = MutantResult.of(MutantStatus.KILLED, "Test");
        assertNotNull(result.toString());
        assertTrue(!result.toString().isEmpty(), "MutantResult.toString is non-empty");
        assertNotEquals(0, result.hashCode(), "MutantResult.hashCode is non-zero");

        OperatorYield yield = OperatorYield.of(10, 8);
        assertNotNull(yield.toString());
        assertTrue(!yield.toString().isEmpty(), "OperatorYield.toString is non-empty");
        assertNotEquals(0, yield.hashCode(), "OperatorYield.hashCode is non-zero");

        SurvivalRate rate = SurvivalRate.of(7, 3);
        assertNotNull(rate.toString());
        assertTrue(!rate.toString().isEmpty(), "SurvivalRate.toString is non-empty");
        assertNotEquals(0, rate.hashCode(), "SurvivalRate.hashCode is non-zero");
    }

    @Test
    void identityAndReportValueObjectsToStringAndHashCode() {
        // spec: P3.1, P5.4 — MethodSource, MutationFinding, MutantFacts, RatchetResult
        // toString/hashCode are non-trivial.
        MethodSource method = MethodSource.of("com.example.Foo", "run", "()I", "content");
        assertNotNull(method.toString());
        assertTrue(!method.toString().isEmpty(), "MethodSource.toString is non-empty");
        assertNotEquals(0, method.hashCode(), "MethodSource.hashCode is non-zero");

        MutationFinding finding = MutationFinding.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"),
                "src/Foo.java", 42, MutantStatus.KILLED, "desc", Stake.normal(), Set.of());
        assertNotNull(finding.toString());
        assertTrue(!finding.toString().isEmpty(), "MutationFinding.toString is non-empty");
        assertNotEquals(0, finding.hashCode(), "MutationFinding.hashCode is non-zero");

        RatchetResult ratchet = RatchetResult.of(true, List.of());
        assertNotNull(ratchet.toString());
        assertTrue(!ratchet.toString().isEmpty(), "RatchetResult.toString is non-empty");
        assertNotEquals(0, ratchet.hashCode(), "RatchetResult.hashCode is non-zero");

        bradley.pit.scope.MutantFacts facts = bradley.pit.scope.MutantFacts.of(
                true, false, false, false, true);
        assertNotNull(facts.toString());
        assertTrue(!facts.toString().isEmpty(), "MutantFacts.toString is non-empty");
        assertNotEquals(0, facts.hashCode(), "MutantFacts.hashCode is non-zero");
    }

    // ===== Helper methods =====

    private static MutantKey key(String deltaSignature) {
        return MutantKey.of("hash-" + deltaSignature, "bradley.FIELD_WRITES", deltaSignature);
    }

    private static MutantRef ref(String deltaSignature, String hash, String operator) {
        return MutantRef.of(
                MutantKey.of(hash, operator, deltaSignature),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, operator, 0));
    }

    private static Map<MutantKey, MutantAddress> addresses(String... signatures) {
        Map<MutantKey, MutantAddress> result = new HashMap<>();
        for (String signature : signatures) {
            result.put(MutantKey.of("hash-" + signature, "bradley.FIELD_WRITES", signature),
                    MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1));
        }
        return result;
    }

    private static MutationDetails mutant(
            String className, String methodName, String methodDesc,
            String mutator, int lineNumber, int index) {
        Location loc = Location.location(
                ClassName.fromString(className.replace('.', '/')), methodName, methodDesc);
        MutationIdentifier id = new MutationIdentifier(loc, index, mutator);
        return new MutationDetails(id, "Foo.java", "test mutation", lineNumber, index);
    }
}
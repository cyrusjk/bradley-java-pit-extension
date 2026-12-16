/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.domain.DomainHandler;
import bradley.pit.domain.DomainPackageReader;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.StakeHandler;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P5.5 run-result-collector contract, derived from
 * {@code docs/history/contracts/P5.5.md} and the S1 skeleton's public types only. The skeleton
 * ({@link ResultCollector}) throws, so every test is red until S5 lands it. Each test names the
 * contract row it encodes — {@code P5.5#O<n>} or {@code P5.5#I<n>} — in its {@code spec:} line.
 */
class ResultCollectorTest {

    // The keyer is the only place the collector learns a mutant's identity (Surface). The fake
    // keyer distinguishes mutants by instruction index so O4 can tell two mutants apart.
    private static MutantKey keyer(MutationDetails d) {
        return MutantKey.of("h", d.getMutator(), "sig-" + d.getFirstIndex());
    }

    private static final String OP = "bradley.FIELD_WRITES";

    private static MutationDetails mutant(int instructionIndex) {
        Location location = new Location(ClassName.fromString("com.example.Foo"), "run", "()V");
        MutationIdentifier id = new MutationIdentifier(location, instructionIndex, OP);
        return new MutationDetails(id, "Fixture.java", "desc", 42, 0);
    }

    private static MutationResult result(int instructionIndex, int testsRun,
            DetectionStatus status, String killingTest) {
        return new MutationResult(mutant(instructionIndex),
                new MutationStatusTestPair(testsRun, status, killingTest));
    }

    private static ClassMutationResults classOf(MutationResult... results) {
        return new ClassMutationResults(Arrays.asList(results));
    }

    // ---- statusOf (O1, O2, O3, failure behaviour) ----

    @Test
    void statusOfDistinguishesKilledFromSurvived() {
        // spec: P5.5#O1 — two different statuses map to different MutantStatuses.
        assertNotEquals(ResultCollector.statusOf(DetectionStatus.KILLED),
                ResultCollector.statusOf(DetectionStatus.SURVIVED));
    }

    @Test
    void statusOfMapsTheSevenVerdictsOneToOne() {
        // spec: P5.5#O2 — each verdict maps 1:1 to the same-named MutantStatus.
        assertEquals(MutantStatus.KILLED, ResultCollector.statusOf(DetectionStatus.KILLED));
        assertEquals(MutantStatus.SURVIVED, ResultCollector.statusOf(DetectionStatus.SURVIVED));
        assertEquals(MutantStatus.TIMED_OUT, ResultCollector.statusOf(DetectionStatus.TIMED_OUT));
        assertEquals(MutantStatus.NON_VIABLE, ResultCollector.statusOf(DetectionStatus.NON_VIABLE));
        assertEquals(MutantStatus.MEMORY_ERROR,
                ResultCollector.statusOf(DetectionStatus.MEMORY_ERROR));
        assertEquals(MutantStatus.RUN_ERROR, ResultCollector.statusOf(DetectionStatus.RUN_ERROR));
        assertEquals(MutantStatus.NO_COVERAGE,
                ResultCollector.statusOf(DetectionStatus.NO_COVERAGE));
    }

    @Test
    void statusOfMapsEquivalentAndIncompleteStates() {
        // spec: P5.5#O3 — EQUIVALENT maps to EQUIVALENT (a proven no-op, not a survivor);
        // NOT_STARTED/STARTED to RUN_ERROR.
        assertEquals(MutantStatus.EQUIVALENT, ResultCollector.statusOf(DetectionStatus.EQUIVALENT));
        assertEquals(MutantStatus.RUN_ERROR, ResultCollector.statusOf(DetectionStatus.NOT_STARTED));
        assertEquals(MutantStatus.RUN_ERROR, ResultCollector.statusOf(DetectionStatus.STARTED));
    }

    @Test
    void statusOfRejectsNull() {
        // spec: P5.5 failure behaviour — a null status is a programmer error.
        assertThrows(NullPointerException.class, () -> ResultCollector.statusOf(null));
    }

    // ---- handleMutationResult / results (O4, O5, O6, I1, I2, I3, immutability) ----

    @Test
    void singleMutantIsRecordedExactlyOnceKeyedByTheKeyer() {
        // spec: P5.5#I1 — a mutant is recorded exactly once, keyed by keyer.apply(details).
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        MutationDetails details = mutant(10);
        collector.handleMutationResult(classOf(
                new MutationResult(details, new MutationStatusTestPair(1, DetectionStatus.KILLED, "T1"))));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertEquals(1, results.size(), "one mutant, one entry");
        assertEquals(MutantStatus.KILLED, results.get(keyer(details)).getStatus());
    }

    @Test
    void handleMutationResultKeysByTheKeyerNotByToString() {
        // spec: P5.5#O4 — N mutants fold into N entries; details that differ only in a way the
        // keyer distinguishes (instruction index) must yield distinct keys.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(
                result(10, 1, DetectionStatus.KILLED, "T1"),
                result(20, 1, DetectionStatus.SURVIVED, null)));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertEquals(2, results.size(), "two mutants, two entries");
        assertEquals(MutantStatus.KILLED, results.get(keyer(mutant(10))).getStatus());
        assertEquals(MutantStatus.SURVIVED, results.get(keyer(mutant(20))).getStatus());
    }

    @Test
    void onlyTheKilledMutantCarriesAKillingTest() {
        // spec: P5.5#O5 — the killed mutant records its killing test; the non-killed one is null.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(
                result(10, 1, DetectionStatus.KILLED, "com.example.T.kills"),
                result(20, 1, DetectionStatus.SURVIVED, null)));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertEquals("com.example.T.kills", results.get(keyer(mutant(10))).killingTest());
        assertNull(results.get(keyer(mutant(20))).killingTest());
    }

    @Test
    void resultsAreTheUnionAcrossClassesWithoutCollision() {
        // spec: P5.5#O6 — several classes union into one map, keyed without cross-class collision.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(result(10, 1, DetectionStatus.KILLED, "T1")));
        collector.handleMutationResult(classOf(result(20, 1, DetectionStatus.SURVIVED, null)));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertEquals(2, results.size());
        assertEquals(MutantStatus.KILLED, results.get(keyer(mutant(10))).getStatus());
        assertEquals(MutantStatus.SURVIVED, results.get(keyer(mutant(20))).getStatus());
    }

    @Test
    void recordedStatusIsAlwaysStatusOfTheReportedStatus() {
        // spec: P5.5#I2 — the recorded status is statusOf(mutationResult.getStatus()), never invented.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(
                result(10, 1, DetectionStatus.KILLED, "T1"),
                result(20, 1, DetectionStatus.NO_COVERAGE, null)));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertEquals(ResultCollector.statusOf(DetectionStatus.KILLED),
                results.get(keyer(mutant(10))).getStatus());
        assertEquals(ResultCollector.statusOf(DetectionStatus.NO_COVERAGE),
                results.get(keyer(mutant(20))).getStatus());
    }

    @Test
    void resultsAreDeterministicAndInInsertionOrder() {
        // spec: P5.5#I3 — iteration order is the order mutants were first encountered, and the
        // same input sequence yields the same order.
        List<MutationResult> sequence = List.of(
                result(10, 1, DetectionStatus.KILLED, "T1"),
                result(20, 1, DetectionStatus.SURVIVED, null),
                result(30, 1, DetectionStatus.NO_COVERAGE, null));

        List<MutantKey> keysA = collectOrderedKeys(sequence);
        List<MutantKey> keysB = collectOrderedKeys(sequence);

        assertEquals(keysA, keysB, "same input sequence must yield the same order");
        assertEquals(List.of(keyer(mutant(10)), keyer(mutant(20)),
                keyer(mutant(30))), keysA);
    }

    @Test
    void resultsReturnsAnImmutableView() {
        // spec: P5.5 Surface — results() returns an immutable view.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(result(10, 1, DetectionStatus.KILLED, "T1")));

        Map<MutantKey, MutantResult> results = collector.getResults();
        assertThrows(UnsupportedOperationException.class,
                () -> results.put(keyer(mutant(99)),
                        MutantResult.of(MutantStatus.KILLED, "x")));
    }

    @Test
    void alreadyReturnedResultsDoNotReflectLaterInput() {
        // spec: P5.5 Surface — a map already returned is not changed by further handleMutationResult.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(result(10, 1, DetectionStatus.KILLED, "T1")));
        Map<MutantKey, MutantResult> first = collector.getResults();

        collector.handleMutationResult(classOf(result(20, 1, DetectionStatus.SURVIVED, null)));

        assertEquals(1, first.size());
        assertFalse(first.containsKey(keyer(mutant(20))));
    }

    @Test
    void findingsCarryIdentityLocationAndDescription() {
        // spec: P5.5#I1 — alongside results, the collector emits one finding per mutant, carrying
        // the identity, source location and description the report writer needs.
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(result(10, 1, DetectionStatus.SURVIVED, null)));

        List<MutationFinding> findings = collector.getFindings();
        assertEquals(1, findings.size());
        MutationFinding finding = findings.get(0);
        assertEquals("Fixture.java", finding.getFile());
        assertEquals(42, finding.getLine());
        assertEquals("desc", finding.getDescription());
        assertEquals("bradley.FIELD_WRITES", finding.getOperatorId());
        assertEquals(keyer(mutant(10)), finding.getKey());
    }

    @Test
    void findingCarriesTheKillingTestsStake() {
        // spec: P7.1#O1 — the finding's stake is its killing test's stake, resolved through the
        // annotation coordinator (the handler reads the killing test's @Stake).
        AnnotationCoordinator coordinator = new AnnotationCoordinator(
                List.of(new StakeHandler()), className -> classWithCriticalStake());
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer, coordinator);
        collector.handleMutationResult(classOf(result(10, 1, DetectionStatus.KILLED,
                "com.example.T.[engine:junit]/[class:com.example.T]/[method:m()]")));
        assertEquals(StakeLevel.CRITICAL, collector.getFindings().get(0).getStake().getLevel());
    }

    /** A class whose method {@code m()} carries {@code @Stake(CRITICAL)}. */
    private static byte[] classWithCriticalStake() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation("Lbradley/annotations/Stake;", false);
        ann.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        ann.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    @Test
    void aTimedOutMutantIsAttributedToItsCoveringTests() {
        // spec: P7.3#O10 — PIT marks a timeout process-wide and carries the mutation's assigned
        // tests in the covering slot; the labels resolve through them exactly as for a survivor.
        AnnotationCoordinator coordinator = new AnnotationCoordinator(
                List.of(new DomainHandler(new DomainPackageReader(name -> null))),
                className -> classWithMethodDomain("m", "warehouse"));
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer, coordinator);
        collector.handleMutationResult(classOf(
                new MutationResult(mutant(10), MutationStatusTestPair.notAnalysed(0,
                        DetectionStatus.TIMED_OUT,
                        List.of("com.example.T.[engine:junit-jupiter]/[class:com.example.T]/[method:m()]")))));

        assertEquals(Set.of("warehouse"), collector.getFindings().get(0).getDomains(),
                "the timed-out mutant is owned by its assigned test");
    }

    @Test
    void anUncoveredMutantIsAttributedToItsClassTestContext() {
        // spec: P7.3#O11 — a NO_COVERAGE mutant's own covering set is empty, but
        // the class is exercised: its untested block is attributed to the class's test context
        // (the union of the class's covering tests) rather than dropped to (no domain).
        AnnotationCoordinator coordinator = new AnnotationCoordinator(
                List.of(new DomainHandler(new DomainPackageReader(name -> null))),
                className -> classWithMethodDomain("m", "cart"));
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer, coordinator);
        collector.handleMutationResult(classOf(
                // a killed sibling: the 3-arg pair carries its killing test as the covering set
                new MutationResult(mutant(10),
                        new MutationStatusTestPair(1, DetectionStatus.KILLED,
                                "com.example.T.[engine:junit-jupiter]/[class:com.example.T]/[method:m()]")),
                // the untested block: empty covering set
                new MutationResult(mutant(20), MutationStatusTestPair.notAnalysed(0,
                        DetectionStatus.NO_COVERAGE, List.of()))));

        List<MutationFinding> findings = collector.getFindings();
        assertEquals(Set.of("cart"), findings.get(0).getDomains(),
                "the killed mutant keeps its own killing test's domain");
        assertEquals(Set.of("cart"), findings.get(1).getDomains(),
                "the untested block is attributed to the class's test context");
    }

    @Test
    void anUncoveredMutantWithNoClassContextStaysUngrouped() {
        // spec: P7.3#O12 — the fallback is the class's test context; a class with
        // no covering tests anywhere has nothing to attribute, and stays ungrouped.
        AnnotationCoordinator coordinator = new AnnotationCoordinator(
                List.of(new DomainHandler(new DomainPackageReader(name -> null))),
                className -> classWithMethodDomain("m", "cart"));
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer, coordinator);
        collector.handleMutationResult(classOf(
                new MutationResult(mutant(10), MutationStatusTestPair.notAnalysed(0,
                        DetectionStatus.NO_COVERAGE, List.of()))));

        assertTrue(collector.getFindings().get(0).getDomains().isEmpty(),
                "an entirely untested class confers no domain");
    }

    /** A class whose method {@code m()} carries {@code @Domain("warehouse")}. */
    private static byte[] classWithMethodDomain(String methodName, String domain) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        AnnotationVisitor ann = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null)
                .visitAnnotation("Lbradley/annotations/Domain;", false);
        ann.visit("value", domain);
        ann.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static List<MutantKey> collectOrderedKeys(List<MutationResult> sequence) {
        ResultCollector collector = new ResultCollector(ResultCollectorTest::keyer);
        collector.handleMutationResult(classOf(sequence.get(0)));
        collector.handleMutationResult(classOf(sequence.get(1), sequence.get(2)));
        return new ArrayList<>(collector.getResults().keySet());
    }
}

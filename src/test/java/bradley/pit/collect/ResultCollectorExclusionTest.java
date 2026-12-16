/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.ExclusionRecord;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

/**
 * Unit acceptance tests for the exclusion diversion at the collection seam (contract P3.5),
 * derived from {@code docs/history/contracts/P3.5.md}. The fixture carries two classes whose methods
 * share the simple name {@code run} — the O2 discriminator: a class-qualified pattern must
 * exclude its own class's mutant only.
 */
class ResultCollectorExclusionTest {

    private static final String OP = "bradley.FIELD_WRITES";

    private static MutantKey keyer(MutationDetails d) {
        return MutantKey.of(
                "h-" + d.getClassName().asJavaName() + "#" + d.getMethod() + "-" + d.getFirstIndex(),
                d.getMutator(), "sig");
    }

    private static MutationDetails mutant(String className, String methodName, int index) {
        Location location = new Location(ClassName.fromString(className), methodName, "()V");
        return new MutationDetails(new MutationIdentifier(location, index, OP),
                "Fixture.java", "desc", 42, 0);
    }

    private static MutationResult result(
            String className, String methodName, int index, DetectionStatus status) {
        return new MutationResult(mutant(className, methodName, index),
                new MutationStatusTestPair(1, status, DetectionStatus.KILLED == status
                        ? "com.example.T.kills" : null));
    }

    private static ClassMutationResults classOf(MutationResult... results) {
        return new ClassMutationResults(Arrays.asList(results));
    }

    private static ResultCollector collector(GlobExclusions exclusions) {
        return new ResultCollector(ResultCollectorExclusionTest::keyer,
                AnnotationCoordinator.empty(), testId -> {},
                mutants -> Map.of(), exclusions);
    }

    @Test
    void aMatchingMutantIsDivertedFromEveryStreamAndRecordedWithItsReason() {
        // spec: P3.5#O1, P3.5#I2 — an excluded mutant enters no findings, no results, no
        // addresses; the exclusion record carries the reason (the matched pattern), the target
        // and the status the result carried.
        ResultCollector collector = collector(GlobExclusions.of(List.of("com.example.Foo")));
        collector.handleMutationResult(classOf(result("com.example.Foo", "run", 10,
                DetectionStatus.KILLED)));

        assertTrue(collector.getFindings().isEmpty(), "no finding for an excluded mutant");
        assertTrue(collector.getResults().isEmpty(), "no result for an excluded mutant");
        assertTrue(collector.getAddresses().isEmpty(), "no address for an excluded mutant");
        List<ExclusionRecord> records = collector.getExclusions();
        assertEquals(1, records.size());
        ExclusionRecord record = records.get(0);
        assertEquals("com.example.Foo", record.getPattern());
        assertEquals("com.example.Foo", record.getClassName());
        assertEquals("run", record.getMethodName());
        assertEquals(OP, record.getOperatorId());
        assertEquals(MutantStatus.KILLED, record.getStatus());
    }

    @Test
    void aNonMatchingMutantIsCollectedUnchanged() {
        // spec: P3.5#O3, P3.5#I1 — a pattern that matches neither lane diverts nothing: the
        // mutant is a finding and a result exactly as with no exclusion configured.
        ResultCollector collector = collector(GlobExclusions.of(List.of("com.other.*")));
        collector.handleMutationResult(classOf(result("com.example.Foo", "run", 10,
                DetectionStatus.KILLED)));

        assertEquals(1, collector.getFindings().size());
        assertEquals(1, collector.getResults().size());
        assertTrue(collector.getExclusions().isEmpty());
    }

    @Test
    void aClassQualifiedAddressExcludesItsOwnClassOnly() {
        // spec: P3.5#O2 — two classes, both with a method named run: the class-qualified pattern
        // excludes one class's mutant and leaves the other class's identically-named method
        // alone. This is the lane PIT's bare-name excludedMethods cannot express.
        ResultCollector collector = collector(GlobExclusions.of(List.of("com.example.Foo#run")));
        collector.handleMutationResult(classOf(result("com.example.Foo", "run", 10,
                DetectionStatus.KILLED)));
        collector.handleMutationResult(classOf(result("com.example.Bar", "run", 20,
                DetectionStatus.SURVIVED)));

        assertEquals(1, collector.getExclusions().size(), "exactly one excluded");
        assertEquals("com.example.Foo", collector.getExclusions().get(0).getClassName());
        assertEquals(1, collector.getFindings().size(), "Bar#run remains a finding");
        assertEquals("h-com.example.Bar#run-20",
                collector.getFindings().get(0).getKey().getMethodContentHash());
    }

    @Test
    void overlappingPatternsExcludeOnceWithTheFirstPatternAsTheReason() {
        // spec: P3.5#O4, P3.5#I3 — both patterns match the same mutant: one record, and the
        // reason is the first in configured order.
        ResultCollector collector =
                collector(GlobExclusions.of(List.of("com.example.*", "com.example.Foo#run")));
        collector.handleMutationResult(classOf(result("com.example.Foo", "run", 10,
                DetectionStatus.KILLED)));

        assertEquals(1, collector.getExclusions().size(), "excluded exactly once");
        assertEquals("com.example.*", collector.getExclusions().get(0).getPattern());
        assertTrue(collector.getResults().isEmpty());
    }

    @Test
    void exclusionRecordsFollowDiscoveryOrderAndCarryTheResultStatus() {
        // spec: P3.5#O5, P3.5#I3 — one record per excluded mutant in discovery order, each
        // carrying the status its result carried: a killed and a survivor are both visible.
        ResultCollector collector = collector(GlobExclusions.of(List.of("com.example.*")));
        collector.handleMutationResult(classOf(
                result("com.example.Foo", "run", 10, DetectionStatus.KILLED),
                result("com.example.Bar", "run", 20, DetectionStatus.SURVIVED)));

        List<ExclusionRecord> records = collector.getExclusions();
        assertEquals(2, records.size());
        assertEquals(MutantStatus.KILLED, records.get(0).getStatus());
        assertEquals(MutantStatus.SURVIVED, records.get(1).getStatus());
        assertEquals("com.example.Foo", records.get(0).getClassName());
        assertEquals("com.example.Bar", records.get(1).getClassName());
    }

    @Test
    void anExcludedMutantLeavesTheAddresserInputUntouchedForItsSiblings() {
        // spec: P3.5#I2 — the addresser still sees the whole class's details, so a sibling's
        // address is resolved and stored unchanged; only the excluded mutant's streams are
        // diverted.
        ResultCollector collector = new ResultCollector(ResultCollectorExclusionTest::keyer,
                AnnotationCoordinator.empty(), testId -> {},
                mutants -> Map.of(mutants.get(0),
                        MutantAddress.of("com.example.Foo", "run", "()V", 42, OP, 1),
                        mutants.get(1),
                        MutantAddress.of("com.example.Foo", "go", "()V", 43, OP, 1)),
                GlobExclusions.of(List.of("com.example.Foo#run")));
        collector.handleMutationResult(classOf(
                result("com.example.Foo", "run", 10, DetectionStatus.KILLED),
                result("com.example.Foo", "go", 20, DetectionStatus.SURVIVED)));

        assertEquals(1, collector.getExclusions().size());
        assertEquals(1, collector.getFindings().size(), "the sibling survives the diversion");
        assertEquals(1, collector.getAddresses().size());
        assertEquals("h-com.example.Foo#go-20",
                collector.getFindings().get(0).getKey().getMethodContentHash());
    }
}
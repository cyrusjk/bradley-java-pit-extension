/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.AccessPathResolver;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.TypeRole;
import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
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

/** The collection-seam wiring of the access-path model (contract P8.6). */
class ResultCollectorAccessPathTest {

    private static final String FIELD_WRITES = "bradley.FIELD_WRITES";

    @Retention(RetentionPolicy.CLASS)
    @interface Component {}

    @Component
    @SuppressWarnings("UnusedVariable") // write-only on purpose: the reflective access path
    static class Bean {
        private int label;

        void setLabel(int value) {
            label = value;
        }
    }

    @SuppressWarnings("UnusedVariable") // write-only on purpose: nothing reads the state
    static class Unmarked {
        private int hidden;

        void setHidden(int value) {
            hidden = value;
        }
    }

    private static byte[] bytesOf(Class<?> type) throws IOException {
        String path = "/" + type.getName().replace('.', '/') + ".class";
        try (java.io.InputStream in = type.getResourceAsStream(path)) {
            return in.readAllBytes();
        }
    }

    private static MutantKey keyer(MutationDetails details) {
        return MutantKey.of("h-" + details.getClassName().asJavaName(), details.getMutator(),
                "sig-" + details.getLineNumber());
    }

    private static ClassMutationResults result(String className, String description) {
        Location location = new Location(ClassName.fromString(className), "set", "(I)V");
        MutationDetails details = new MutationDetails(
                new MutationIdentifier(location, 1, FIELD_WRITES), "Fixture.java", description,
                10, 0);
        return new ClassMutationResults(List.of(new MutationResult(
                details, new MutationStatusTestPair(1, DetectionStatus.SURVIVED, null))));
    }

    private static AccessPathResolver resolver() throws IOException {
        Map<String, byte[]> bytes = Map.of(
                Bean.class.getName(), bytesOf(Bean.class),
                Unmarked.class.getName(), bytesOf(Unmarked.class));
        return new AccessPathResolver(bytes::get,
                List.of(Bean.class.getName(), Unmarked.class.getName()));
    }

    @Test
    void aFindingCollectedWithAResolverCarriesItsAccessPathDecision() throws IOException {
        // spec: P8.6#O1, P8.6#O2 — the collector attaches the matrix decision to the finding: a
        // framework bean's unread field write is suppressed (reflective).
        ResultCollector collector = new ResultCollector(
                ResultCollectorAccessPathTest::keyer, AnnotationCoordinator.empty(), id -> {},
                mutants -> Map.of(), GlobExclusions.none(), resolver());
        collector.handleMutationResult(result(Bean.class.getName(), "removed the write to label"));

        MutationFinding finding = collector.getFindings().get(0);
        AccessPathDecision decision = finding.getAccessPath();
        assertEquals(TypeRole.FRAMEWORK_BEAN, decision.getTypeRole());
        assertEquals(ApplicabilityPolicy.SUPPRESS, decision.getPolicy());
        assertFalse(decision.isStateRead());
        assertTrue(decision.getReason().contains("reflective"), decision.getReason());
    }

    @Test
    void anUnclassifiedTypeMutatesByDefaultAndKeepsTheSuppressionOutOfTheCount() throws IOException {
        // spec: P8.6#O3, P8.6#I1 — an unclassifiable type produces a finding that mutates with the
        // unclassifiable reason recorded.
        ResultCollector collector = new ResultCollector(
                ResultCollectorAccessPathTest::keyer, AnnotationCoordinator.empty(), id -> {},
                mutants -> Map.of(), GlobExclusions.none(), resolver());
        collector.handleMutationResult(
                result(Unmarked.class.getName(), "removed the write to hidden"));

        AccessPathDecision decision = collector.getFindings().get(0).getAccessPath();
        assertEquals(TypeRole.UNCLASSIFIED, decision.getTypeRole());
        assertEquals("no role markers; no direct field read in bytecode",
                decision.getTypeRoleReason());
        assertEquals(ApplicabilityPolicy.MUTATE, decision.getPolicy());
        assertFalse(decision.isStateRead());
    }

    @Test
    void withoutAResolverTheFindingCarriesNoAccessPathFacts() {
        // spec: P8.6#I5 — the pre-P8.6 collector shape: no resolver, no access-path facts, and the
        // mutant is still a finding and a result.
        ResultCollector collector = new ResultCollector(
                ResultCollectorAccessPathTest::keyer, AnnotationCoordinator.empty(), id -> {},
                mutants -> Map.of());
        collector.handleMutationResult(result(Bean.class.getName(), "removed the write to label"));

        assertEquals(1, collector.getFindings().size());
        assertEquals(1, collector.getResults().size());
        assertNull(collector.getFindings().get(0).getAccessPath());
    }
}

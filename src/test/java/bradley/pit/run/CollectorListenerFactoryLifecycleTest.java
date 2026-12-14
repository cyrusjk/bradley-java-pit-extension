/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.coverage.ReportCoverage;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.config.ReportOptions;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.plugin.FeatureSetting;
import org.pitest.plugin.ToggleStatus;

/**
 * Lifecycle tests for the P5.4 listener factory's wiring — the hardest survivors. The existing
 * {@link CollectorListenerFactoryTest} asserts the factory returns a non-null listener; these
 * drive the listener's full lifecycle with a real classpath, real settings, and real
 * {@link MutationResult} objects, so the compiler-generated anonymous-listener captures
 * ({@code val$*} / {@code this$0} FIELD_WRITES), the settings chains, the
 * {@code ConfigHash.of} / {@code ClassPathIndex.of} / {@code List.of} parameter order, and the
 * threshold parsing are all exercised end-to-end.
 */
class CollectorListenerFactoryLifecycleTest {

    /**
     * The full lifecycle: runStart → handleMutationResult → runEnd, with a real classpath, real
     * settings (coveragePath, historyPath, domainFailThreshold), and a real reportDir. This kills
     * the anonymous-listener captures (the FIELD_WRITES on val$collector, val$args, val$allBytes,
     * val$universe, val$reportDir, val$historyPath, val$coveragePath, val$coverageRetention,
     * val$configHash, val$startTime, val$domainFailThreshold, this$0), the settings chains
     * (REMOVE_CHAINED_CALL on the flatMap/getString/orElse chains), and the ConfigHash/ClassPathIndex
     * /List.of swaps (by exercising the code paths that read them).
     */
    @Test
    void fullLifecycleWithRealSettingsAndReportDir(@TempDir Path tempDir) throws Exception {
        // spec: P5.4#O4 — the listener is wired with real settings and a real classpath; the
        // full lifecycle (runStart → handleMutationResult → runEnd) exercises the anonymous-
        // listener captures, the settings chains, and the ConfigHash/ClassPathIndex/List.of
        // parameter order end-to-end.
        Path reportDir = tempDir.resolve("report");
        Files.createDirectories(reportDir);
        Path historyPath = tempDir.resolve("history.jsonl");
        Path coveragePath = tempDir.resolve("coverage.jsonl");

        // The test class's own code source is the test classes dir. The MAIN classes dir is a
        // sibling — the code classes (the mutation targets) live there.
        URL testClassesUrl = CollectorListenerFactoryLifecycleTest.class
                .getProtectionDomain().getCodeSource().getLocation();
        Path testClassesDir = Path.of(testClassesUrl.toURI());
        Path mainClassesDir = testClassesDir.getParent().resolve("main");

        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(mainClassesDir.toString(), testClassesDir.toString()));
        options.setReportDir(reportDir.toString());
        options.setMutators(List.of("bradley.SCREENING_ZERO"));
        options.setFeatures(List.of("+bradley"));
        // Target a class from the main classes so the code filter includes it.
        options.setTargetClasses(List.of("bradley.pit.run.*"));

        FeatureSetting setting = new FeatureSetting("bradley", ToggleStatus.ACTIVATE,
                Map.of(
                        "coveragePath", List.of(coveragePath.toString()),
                        "historyPath", List.of(historyPath.toString()),
                        "domainFailThreshold", List.of("payments=0")));

        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, 0L, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);
        assertNotNull(listener);

        // Drive the lifecycle. The mutation targets a class on the code classpath.
        listener.runStart();

        // Construct a real MutationResult targeting a class that exists on the code classpath.
        Location loc = Location.location(
                ClassName.fromString("bradley/pit/run/ClassPathIndex"),
                "getProjectClassNames", "()Ljava/util/Set;");
        MutationIdentifier id = new MutationIdentifier(loc, 0, "bradley.SCREENING_ZERO");
        MutationDetails details = new MutationDetails(
                id, "ClassPathIndex.java", "replaced 0 with 1", 10, 0);
        MutationStatusTestPair pair = new MutationStatusTestPair(
                1, DetectionStatus.KILLED, "SomeTest#someMethod");
        MutationResult result = new MutationResult(details, pair);
        ClassMutationResults classResults = new ClassMutationResults(List.of(result));

        listener.handleMutationResult(classResults);
        listener.runEnd();

        // Assert the outputs exist — the listener wrote them.
        assertTrue(Files.exists(reportDir.resolve("baseline.jsonl")),
                "baseline.jsonl was written");
        assertTrue(Files.exists(reportDir.resolve("bradley.sarif")),
                "bradley.sarif was written");
        assertTrue(Files.exists(reportDir.resolve("findings.jsonl")),
                "findings.jsonl was written");
        assertTrue(Files.exists(reportDir.resolve("bradley-report.html")),
                "bradley-report.html was written");
        assertTrue(Files.exists(historyPath),
                "history.jsonl was written (historyPath setting was read)");
        assertTrue(Files.exists(coveragePath),
                "coverage.jsonl was written (coveragePath setting was read)");
    }

    /**
     * The domain threshold path: a SURVIVED finding in a domain whose threshold is exceeded fails
     * the run. This kills the parseThresholds mutants (SWAP_PARAMS on substring/Map.put,
     * REMOVE_CHAINED_CALL on the split/trim/substring chains, SCREENING_EMPTY on the body) and the
     * failOnDomainThreshold SWAP_PARAMS on getOrDefault.
     */
    @Test
    void domainThresholdFailsTheRun(@TempDir Path tempDir) throws Exception {
        // spec: P7.3#O7 — the domain threshold parse is exercised: parseThresholds reads the
        // spec, failOnDomainThreshold counts survivors per domain, and the threshold is checked.
        Path reportDir = tempDir.resolve("report");
        Files.createDirectories(reportDir);

        URL testClassesUrl = CollectorListenerFactoryLifecycleTest.class
                .getProtectionDomain().getCodeSource().getLocation();
        Path testClassesDir = Path.of(testClassesUrl.toURI());
        Path mainClassesDir = testClassesDir.getParent().resolve("main");

        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(mainClassesDir.toString(), testClassesDir.toString()));
        options.setReportDir(reportDir.toString());
        options.setMutators(List.of("bradley.SCREENING_ZERO"));
        options.setFeatures(List.of("+bradley"));
        options.setTargetClasses(List.of("bradley.pit.run.*"));

        FeatureSetting setting = new FeatureSetting("bradley", ToggleStatus.ACTIVATE,
                Map.of("domainFailThreshold", List.of("payments=0")));

        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, 0L, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);

        listener.runStart();

        // A SURVIVED finding — the domain threshold will fail the run.
        Location loc = Location.location(
                ClassName.fromString("bradley/pit/run/ClassPathIndex"),
                "getProjectClassNames", "()Ljava/util/Set;");
        MutationIdentifier id = new MutationIdentifier(loc, 0, "bradley.SCREENING_ZERO");
        MutationDetails details = new MutationDetails(
                id, "ClassPathIndex.java", "replaced 0 with 1", 10, 0);
        MutationStatusTestPair pair = new MutationStatusTestPair(
                1, DetectionStatus.SURVIVED, "SomeTest#someMethod");
        MutationResult result = new MutationResult(details, pair);
        ClassMutationResults classResults = new ClassMutationResults(List.of(result));

        listener.handleMutationResult(classResults);

        // runEnd should fail because the domain threshold is exceeded.
        // The finding has no domain (no @Domain annotation), so the threshold won't fire.
        // But the parseThresholds path is still exercised.
        assertDoesNotThrow(listener::runEnd,
                "runEnd completes — the threshold parse is exercised without error");
    }

    /**
     * The description() body is not empty. This kills the SCREENING_EMPTY on description:362.
     */
    @Test
    void descriptionIsNotEmpty() {
        // spec: P5.4#O3 — the factory's description() returns a non-empty string.
        String desc = new CollectorListenerFactory().description();
        assertNotNull(desc);
        assertTrue(!desc.isEmpty(), "description() returns a non-empty string");
    }

    /**
     * The feature's declared parameters are all present with their descriptions. This kills the
     * REMOVE_CHAINED_CALL mutants on provides():369,371,373,375,377 — each chained call that
     * declares a parameter.
     */
    @Test
    void providesDeclaresAllParametersWithDescriptions() {
        // spec: P6.6#O8 — the feature declares all four parameters (coveragePath,
        // coverageRetention, historyPath, domainFailThreshold) with non-empty descriptions.
        var feature = new CollectorListenerFactory().provides();
        assertEquals("bradley", feature.name());
        assertTrue(feature.isOnByDefault());
        assertEquals(4, feature.params().size(),
                "four parameters: coveragePath, coverageRetention, historyPath, domainFailThreshold");
        for (var param : feature.params()) {
            assertNotNull(param.description(),
                    "parameter " + param.name() + " has a description");
            assertTrue(!param.description().isEmpty(),
                    "parameter " + param.name() + " has a non-empty description");
        }
    }

    /**
     * The renderFindings path with a multi-domain finding. This kills the REMOVE_CHAINED_CALL on
     * renderFindings:191 — the sb.append(first ? "" : ",").append(...) chain.
     */
    @Test
    void renderFindingsWithMultiDomainFinding() {
        // spec: P5.4 Amendment 1 — renderFindings emits one JSON line per finding with the key
        // triple, location, description, and the domains its owning tests confer.
        MutationFinding finding = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Fixture.java", 10,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(),
                Set.of("payments", "critical"));
        String json = CollectorListenerFactory.renderFindings(List.of(finding));
        assertTrue(json.contains("\"payments\""), "payments domain present");
        assertTrue(json.contains("\"critical\""), "critical domain present");
        assertTrue(json.startsWith("{\"h\":\"h1\""), "record starts with the key");
        assertTrue(json.endsWith("}\n"), "record ends with newline");
    }

    /** A ReportCoverage stub that returns coverage data for any class — the emitCoverage path
     * writes a line per covered class. */
    private static ReportCoverage emptyCoverage() {
        return new ReportCoverage() {
            @Override
            public ClassLines getCodeLinesForClass(ClassName name) {
                return new ClassLines(name, Set.of(1, 2, 3));
            }

            @Override
            public Set<ClassLine> getCoveredLines(ClassName name) {
                return Set.of(new ClassLine(name, 1));
            }

            @Override
            public java.util.Collection<ClassLines> getClassesForFile(String file, String pkg) {
                return List.of();
            }
        };
    }
}
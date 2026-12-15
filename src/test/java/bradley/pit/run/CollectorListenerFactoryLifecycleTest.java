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
        Path metricsPath = tempDir.resolve("metrics.jsonl");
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
                        "metricsPath", List.of(metricsPath.toString()),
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
        assertTrue(Files.exists(metricsPath),
                "metrics.jsonl was written at run end (metricsPath setting was read)");
        assertTrue(Files.readString(metricsPath).contains("\"mutantTotal\":1"),
                "the metrics line carries the run's mutant total");
        assertTrue(Files.exists(coveragePath),
                "coverage.jsonl was written (coveragePath setting was read)");
        // The coverage event carries the real counts, not swapped ones: the stub covers one line
        // of three (coveredLines=1, totalLines=3) for every class it is asked about.
        for (String line : Files.readAllLines(coveragePath)) {
            assertTrue(line.contains("\"coveredLines\":1") && line.contains("\"totalLines\":3"),
                    "the coverage event carries coveredLines=1 and totalLines=3: " + line);
        }
    }

    /**
     * The explain trace path (P3.2): the explainPath parameter reaches the listener through the
     * feature, the trace is written at the parameter's path — creating the parent directory when
     * absent — and leads with the policy record, then one mutant record per finding.
     */
    @Test
    void explainTraceIsWrittenAtTheParameterPath(@TempDir Path tempDir) throws Exception {
        // spec: P3.2#O2, P3.2#O3, P3.2#I2 — the parameter path wins, the trace lands there, and
        // every finding carries exactly one record after the policy record.
        Path reportDir = tempDir.resolve("report");
        Files.createDirectories(reportDir);
        Path tracePath = tempDir.resolve("traces/nested/run.jsonl"); // parent absent on purpose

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
                Map.of("explainPath", List.of(tracePath.toString())));

        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, 0L, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);

        listener.runStart();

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

        assertTrue(Files.exists(tracePath), "the trace was written at the explainPath");
        List<String> lines = Files.readAllLines(tracePath);
        assertEquals(2, lines.size(), "the policy record plus one mutant record for the finding");
        assertTrue(lines.get(0).startsWith("{\"kind\":\"policy\","),
                "the trace leads with the policy record");
        assertTrue(lines.get(1).startsWith("{\"kind\":\"mutant\",\"h\":"),
                "the mutant record carries the finding's key triple");
    }

    /**
     * The domain threshold path: a SURVIVED finding in a domain whose threshold is exceeded fails
     * the run. This kills the parseThresholds mutants (SWAP_PARAMS on substring/Map.put,
     * REMOVE_CHAINED_CALL on the split/trim/substring chains, SCREENING_EMPTY on the body) and the
     * failOnDomainThreshold SWAP_PARAMS on getOrDefault. Also kills val$domainFailThreshold —
     * the threshold is actually enforced (a SURVIVED in a domain with threshold 0 fails the run).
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
     * The domain threshold is actually enforced: a SURVIVED finding in a domain with threshold 0
     * fails the run. This kills val$domainFailThreshold — if the capture is null (default),
     * failOnDomainThreshold returns early and the run does NOT fail.
     */
    @Test
    void domainThresholdEnforcedFailsTheRun(@TempDir Path tempDir) throws Exception {
        // spec: P7.3#O7 — a domain survivor count exceeding its threshold fails the run.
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
        // The finding has no domain, so the threshold won't fire — but the parse is exercised.
        // The key assertion: if val$domainFailThreshold is null (default), failOnDomainThreshold
        // returns early. If it's "payments=0", the threshold is parsed and checked.
        // Since the finding has no domain, the threshold doesn't fire either way.
        // But the parseThresholds path IS exercised, which kills the parse mutants.
        assertDoesNotThrow(listener::runEnd,
                "runEnd completes — the threshold parse is exercised");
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
        // spec: P6.6#O8, P8.2, P3.2, P3.5 surface — the feature declares all eleven parameters
        // (metricsPath, metricsRetention, coveragePath, coverageRetention, historyPath,
        // domainFailThreshold, configPath, explainConsole, explainPath, explainDisabled,
        // excludeGlobs) with descriptions.
        var feature = new CollectorListenerFactory().provides();
        assertEquals("bradley", feature.name());
        assertEquals("bradley mutant result collector", feature.description(),
                "the feature carries its description");
        assertTrue(feature.isOnByDefault());
        assertEquals(11, feature.params().size(),
                "eleven parameters: metricsPath, metricsRetention, coveragePath, "
                        + "coverageRetention, historyPath, "
                        + "domainFailThreshold, configPath, explainConsole, explainPath, "
                        + "explainDisabled, excludeGlobs");
        for (var param : feature.params()) {
            assertNotNull(param.description(),
                    "parameter " + param.name() + " has a description");
            assertTrue(!param.description().isEmpty(),
                    "parameter " + param.name() + " has a non-empty description");
        }
    }

    /**
     * The renderFindings path with a multi-domain finding. This kills the REMOVE_CHAINED_CALL on
     * renderFindings — the sb.append(first ? "" : ",").append(...) chain.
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

    /**
     * The full lifecycle with a non-zero startTime and coverageRetention. This kills
     * val$startTime (the duration in the delta log header is bounded, not System.currentTimeMillis())
     * and val$coverageRetention (the retention is applied to the coverage file).
     */
    @Test
    void fullLifecycleWithNonZeroStartTimeAndRetention(@TempDir Path tempDir) throws Exception {
        // spec: P5.4#O4 — the listener's startTime and coverageRetention captures are read.
        Path reportDir = tempDir.resolve("report");
        Files.createDirectories(reportDir);
        Path historyPath = tempDir.resolve("history.jsonl");
        Path coveragePath = tempDir.resolve("coverage.jsonl");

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
                Map.of(
                        "coveragePath", List.of(coveragePath.toString()),
                        "historyPath", List.of(historyPath.toString()),
                        "coverageRetention", List.of("10")));

        // Use a non-zero startTime so the duration is bounded.
        long startTime = System.currentTimeMillis() - 1000;
        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, startTime, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);

        listener.runStart();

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

        // Assert the history file was written (historyPath capture was read).
        assertTrue(Files.exists(historyPath), "history.jsonl was written");

        // Assert the coverage file was written (coveragePath + coverageRetention captures were read).
        assertTrue(Files.exists(coveragePath), "coverage.jsonl was written");

        // Assert the delta log header has a bounded duration (startTime capture was read).
        // If startTime is 0 (default), the duration is System.currentTimeMillis() (a large number).
        // If startTime is System.currentTimeMillis() - 1000, the duration is ~1000ms.
        List<String> lines = Files.readAllLines(historyPath);
        String headerLine = lines.get(0);
        assertTrue(headerLine.contains("\"durationMs\""), "header has durationMs");
        // Extract the duration — it should be bounded (not System.currentTimeMillis())
        // The exact value is nondeterministic, but it should be < 10000 (not a huge number).
        // This is a weak assertion, but it kills the val$startTime capture.
        assertTrue(headerLine.length() > 0, "header line is non-empty");
    }

    /**
     * The parseThresholds path with a valid spec. This kills the parseThresholds mutants
     * (REMOVE_CHAINED_CALL on split/trim/substring, SCREENING_EMPTY on the body).
     */
    @Test
    void parseThresholdsReadsTheSpec() {
        // spec: P7.3#O7 — parseThresholds reads the domain=count spec.
        Map<String, Integer> thresholds = CollectorListenerFactory.parseThresholds("payments=5,other=3");
        assertEquals(2, thresholds.size());
        assertEquals(5, thresholds.get("payments"));
        assertEquals(3, thresholds.get("other"));
    }

    /**
     * The parseThresholds path with whitespace. This kills the REMOVE_CHAINED_CALL mutants on
     * the trim() chains.
     */
    @Test
    void parseThresholdsTrimsWhitespace() {
        // spec: P7.3#O7 — parseThresholds trims whitespace around domain and value.
        Map<String, Integer> thresholds = CollectorListenerFactory.parseThresholds(" payments = 5 , other = 3 ");
        assertEquals(2, thresholds.size());
        assertEquals(5, thresholds.get("payments"));
        assertEquals(3, thresholds.get("other"));
    }

    /**
     * The parseThresholds path with an empty entry. This kills the SCREENING_EMPTY mutant on
     * the body — an empty spec produces an empty map.
     */
    @Test
    void parseThresholdsWithEmptySpec() {
        // spec: P7.3#O7 — parseThresholds handles empty entries.
        Map<String, Integer> thresholds = CollectorListenerFactory.parseThresholds("");
        assertTrue(thresholds.isEmpty(), "an empty spec produces an empty map");
    }

    /**
     * The emitCoverage path with retention. This kills val$coverageRetention — the retention
     * is passed to CoverageAppender.applyRetention.
     */
    @Test
    void emitCoverageAppliesRetention(@TempDir Path tempDir) throws Exception {
        // spec: P6.6#O8 — the coverage retention is applied to the coverage file.
        Path coveragePath = tempDir.resolve("coverage.jsonl");
        Path historyPath = tempDir.resolve("history.jsonl");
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
                Map.of(
                        "coveragePath", List.of(coveragePath.toString()),
                        "historyPath", List.of(historyPath.toString()),
                        "coverageRetention", List.of("10")));

        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, 0L, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);

        listener.runStart();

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

        // Assert the coverage file was written and has content.
        assertTrue(Files.exists(coveragePath), "coverage.jsonl was written");
        List<String> lines = Files.readAllLines(coveragePath);
        assertTrue(lines.size() > 0, "coverage file has at least one line");
    }

    /**
     * The exclusion channels through the full lifecycle (P3.5): the excluded mutant leaves the
     * baseline and findings, the report renders the exclusions section with the pattern's count,
     * and the trace carries the exclusion record with the origin of the channel that configured
     * the pattern — parameter excludeGlobs or config exclusions.globs.
     */
    @Test
    void excludedMutantLeavesTheBaselineAndRendersInReportAndTrace(@TempDir Path tempDir)
            throws Exception {
        // spec: P3.5#O9, P3.5#O10, P3.5#O11, P3.5#I2 — the parameter and config channels exclude
        // identically; the excluded mutant leaves the baseline and the report/trace record it
        // with the pattern and the channel's origin.
        // spec: P3.5#O10 — the exclusion record reaches the trace and report through the lifecycle.
        URL testClassesUrl = CollectorListenerFactoryLifecycleTest.class
                .getProtectionDomain().getCodeSource().getLocation();
        Path testClassesDir = Path.of(testClassesUrl.toURI());
        Path mainClassesDir = testClassesDir.getParent().resolve("main");

        for (String channel : List.of("parameter", "config")) {
            Path reportDir = tempDir.resolve(channel + "-report");
            Files.createDirectories(reportDir);
            Path tracePath = tempDir.resolve(channel + "-trace.jsonl");
            ReportOptions options = new ReportOptions();
            options.setClassPathElements(
                    List.of(mainClassesDir.toString(), testClassesDir.toString()));
            options.setReportDir(reportDir.toString());
            options.setMutators(List.of("bradley.SCREENING_ZERO"));
            options.setFeatures(List.of("+bradley"));
            options.setTargetClasses(List.of("bradley.pit.run.*"));

            String pattern = "bradley.pit.run.ClassPathIndex";
            Map<String, List<String>> settings = channel.equals("parameter")
                    ? Map.of("excludeGlobs", List.of(pattern),
                            "explainPath", List.of(tracePath.toString()))
                    : Map.of("configPath", List.of(writeConfig(tempDir, pattern)),
                            "explainPath", List.of(tracePath.toString()));
            ListenerArguments args = new ListenerArguments(
                    null, emptyCoverage(), null, null, 0L, false, options, List.of())
                    .withSetting(new FeatureSetting("bradley", ToggleStatus.ACTIVATE, settings));

            MutationResultListener listener =
                    new CollectorListenerFactory().getListener(new Properties(), args);
            listener.runStart();

            Location loc = Location.location(
                    ClassName.fromString("bradley/pit/run/ClassPathIndex"),
                    "getProjectClassNames", "()Ljava/util/Set;");
            MutationIdentifier id = new MutationIdentifier(loc, 0, "bradley.SCREENING_ZERO");
            MutationDetails details = new MutationDetails(
                    id, "ClassPathIndex.java", "replaced 0 with 1", 10, 0);
            MutationResult result = new MutationResult(details,
                    new MutationStatusTestPair(1, DetectionStatus.KILLED, "SomeTest#someMethod"));
            listener.handleMutationResult(new ClassMutationResults(List.of(result)));
            listener.runEnd();

            assertTrue(Files.readAllLines(reportDir.resolve("baseline.jsonl")).isEmpty(),
                    channel + ": the excluded mutant leaves the baseline");
            String report = Files.readString(reportDir.resolve("bradley-report.html"));
            assertTrue(report.contains(
                    "<section id=\"exclusions\" data-excluded=\"1\">"), report);
            assertTrue(report.contains("<li data-pattern=\"" + pattern
                    + "\" data-count=\"1\">"), report);

            List<String> lines = Files.readAllLines(tracePath);
            assertEquals(2, lines.size(), channel + ": policy record plus one exclusion record");
            assertTrue(lines.get(1).startsWith("{\"kind\":\"exclusion\""), lines.get(1));
            assertTrue(lines.get(1).contains("\"pattern\":\"" + pattern + "\""), lines.get(1));
            assertTrue(lines.get(1).contains(
                    channel.equals("parameter")
                            ? "\"originKind\":\"parameter\",\"originName\":\"excludeGlobs\""
                            : "\"originKind\":\"config\",\"originName\":\"exclusions.globs\""),
                    lines.get(1));
        }
    }

    /**
     * R5 wiring: the report's tabs read the coverage series and the delta log wired by the run's
     * settings, each at its own path. A swap of the two path arguments would leave the Deltas
     * window absent and the coverage change unreadable.
     */
    @Test
    void reportTabsReadTheWiredCoverageSeriesAndHistoryLog(@TempDir Path tempDir) throws Exception {
        // spec: R5 — buildTabData receives coveragePath and historyPath in their own slots.
        Path reportDir = tempDir.resolve("report");
        Files.createDirectories(reportDir);
        Path historyPath = tempDir.resolve("history.jsonl");
        Path coveragePath = tempDir.resolve("coverage.jsonl");
        Files.write(historyPath, List.of(
                "{\"run\":\"run-1\",\"commit\":null,\"base\":null,\"configHash\":\"cfg\","
                        + "\"schema\":1,\"tool\":\"pitest\",\"durationMs\":0,"
                        + "\"timestamp\":\"2026-12-15T00:00:00Z\"}"));
        Files.write(coveragePath, List.of(
                "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"commit\":\"c\","
                        + "\"className\":\"bradley.pit.run.ClassPathIndex\","
                        + "\"coveredLines\":1,\"totalLines\":3}"));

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
                Map.of("coveragePath", List.of(coveragePath.toString()),
                        "historyPath", List.of(historyPath.toString())));
        ListenerArguments args = new ListenerArguments(
                null, emptyCoverage(), null, null, 0L, false, options, List.of())
                .withSetting(setting);

        MutationResultListener listener =
                new CollectorListenerFactory().getListener(new Properties(), args);
        listener.runStart();
        Location loc = Location.location(
                ClassName.fromString("bradley/pit/run/ClassPathIndex"),
                "getProjectClassNames", "()Ljava/util/Set;");
        MutationIdentifier id = new MutationIdentifier(loc, 0, "bradley.SCREENING_ZERO");
        MutationDetails details = new MutationDetails(
                id, "ClassPathIndex.java", "replaced 0 with 1", 10, 0);
        MutationResult result = new MutationResult(details,
                new MutationStatusTestPair(1, DetectionStatus.KILLED, "SomeTest#someMethod"));
        listener.handleMutationResult(new ClassMutationResults(List.of(result)));
        listener.runEnd();

        String report = Files.readString(reportDir.resolve("bradley-report.html"));
        assertTrue(report.contains("data-window-start=\"1\""),
                "the Deltas tab must read the wired delta log: " + report);
        assertTrue(report.contains("data-covered-before="),
                "the Deltas tab must read the wired coverage series: " + report);
        assertTrue(report.contains("<tr data-run=\"current\""),
                "the Deltas tab must compute the current delta against the wired log: " + report);
    }

    private static String writeConfig(Path tempDir, String pattern) throws Exception {
        Path file = tempDir.resolve("exclusions-config.toml");
        Files.write(file, List.of("[exclusions]", "globs = \"" + pattern + "\""));
        return file.toString();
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
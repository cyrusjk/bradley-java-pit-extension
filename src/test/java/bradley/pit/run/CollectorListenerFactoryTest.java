/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.collect.GlobExclusions;
import bradley.pit.collect.ResultCollector;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.ReportConfig;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.classinfo.ClassName;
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
import org.pitest.plugin.Feature;
import org.pitest.plugin.FeatureParameter;
import org.pitest.plugin.FeatureSetting;
import org.pitest.plugin.ToggleStatus;

/**
 * Blind acceptance tests for the P5.4 listener factory, derived from
 * {@code docs/history/contracts/P5.4.md} and the S1 skeleton's public API only.
 * {@link CollectorListenerFactory#name} and {@link CollectorListenerFactory#getListener} throw, so
 * every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P5.4#O<n>} — in its {@code spec:} line.
 */
class CollectorListenerFactoryTest {

    @Test
    void nameIsExactlyBradley() {
        // spec: P5.4#O3 — the feature name is exactly "bradley", so PIT loads this listener and no
        // other plugin collides with it.
        assertEquals("bradley", new CollectorListenerFactory().name());
    }

    @Test
    void getListenerReturnsANonNullDistinctListener(@TempDir Path tempDir) {
        // spec: P5.4#O4 — a classpath carrying a compiled class yields a non-null listener, distinct
        // across calls, never a no-op that collects nothing.
        ListenerArguments args = listenerArguments(tempDir);
        CollectorListenerFactory factory = new CollectorListenerFactory();

        MutationResultListener first = factory.getListener(new Properties(), args);
        MutationResultListener second = factory.getListener(new Properties(), args);

        assertNotNull(first, "the factory must return a real listener, not a no-op");
        assertNotSame(first, second, "each call must return a distinct listener");
    }

    @Test
    void failOnCriticalThrowsWhenACriticalFindingExists() {
        // spec: P7.1#O7 — a CRITICAL finding fails the run, after every mutant has been processed.
        MutationFinding critical = MutationFinding.of(
                MutantKey.of("h", "OP", "<none>"), "F.java", 1, MutantStatus.SURVIVED, "d",
                Stake.of(StakeLevel.CRITICAL, Set.of(), ""));
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> CollectorListenerFactory.failOnCritical(List.of(critical)));
        assertTrue(e.getMessage().contains("CRITICAL"));
    }

    @Test
    void failOnCriticalIsANoOpWithoutACriticalFinding() {
        // spec: P7.1#O7 — no CRITICAL finding, no failure.
        MutationFinding normal = MutationFinding.of(
                MutantKey.of("h", "OP", "<none>"), "F.java", 1, MutantStatus.SURVIVED, "d",
                Stake.normal());
        assertDoesNotThrow(() -> CollectorListenerFactory.failOnCritical(List.of(normal)));
    }

    @Test
    void providesDeclaresTheSeriesAndStateFeature() {
        // spec: P6.6, P3.2, P3.5 surface — the feature is named "bradley", on by default, and
        // carries the mutation-series (metricsPath/metricsRetention) and coverage-series
        // (coveragePath/coverageRetention) parameters, the delta/gating parameters, the P3.2 explain
        // parameters (explainConsole, explainPath, explainDisabled) and the P3.5 exclusion
        // parameter (excludeGlobs) the listener reads from args.settings().
        Feature feature = new CollectorListenerFactory().provides();
        assertEquals("bradley", feature.name());
        assertTrue(feature.isOnByDefault());
        List<String> params = feature.params().stream()
                .map(FeatureParameter::name)
                .collect(java.util.stream.Collectors.toList());
        assertEquals(List.of("metricsPath", "metricsRetention", "coveragePath", "coverageRetention",
                        "historyPath", "domainFailThreshold",
                        "configPath", "explainConsole", "explainPath", "explainDisabled",
                        "excludeGlobs"),
                params);
    }

    @Test
    void invalidExplainParameterFailsAtListenerCreation(@TempDir Path tempDir) {
        // spec: P3.2#O7, P3.2#I4 — an invalid explain parameter fails when the listener is
        // created, before any mutation work, naming the parameter.
        ListenerArguments args = listenerArguments(tempDir).withSetting(new FeatureSetting(
                "bradley", ToggleStatus.ACTIVATE,
                Map.of("explainConsole", List.of("perhaps"))));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new CollectorListenerFactory().getListener(new Properties(), args));
        assertTrue(error.getMessage().contains("explainConsole"), error.getMessage());
    }

    @Test
    void findingsRecordEveryMutantAsOneJsonLine() {
        // spec: P5.4 Amendment 1 — findings.jsonl is the per-mutant record a report writer
        // consumes: one line per mutant, killed included, carrying the key triple, the source
        // location, the mutation's own description, the domains its owning tests confer, and the
        // @Survivable acknowledgement (element null, text "", domains [] when unacknowledged).
        MutationFinding multiDomain = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Fixture.java", 10,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(),
                Set.of("payments", "critical"));
        MutationFinding killedUngrouped = MutationFinding.of(
                MutantKey.of("h2", "bradley.FIELD_WRITES", "d2"), "src/Other.java", 20,
                MutantStatus.KILLED, "removed write to <field>", Stake.normal());
        MutationFinding acknowledged = MutationFinding.of(
                MutantKey.of("h3", "bradley.SCREENING_ZERO", "d3"), "src/Fixture.java", 30,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(), Set.of(),
                new SurvivableAcknowledgement("FixtureTest#acknowledgedIsTouched",
                        "summary figure stays until the redesign", Set.of("payments")));

        List<String> lines = CollectorListenerFactory
                .renderFindings(List.of(multiDomain, killedUngrouped, acknowledged))
                .lines().collect(java.util.stream.Collectors.toList());

        assertEquals(3, lines.size(), "one line per finding, killed included");
        // The domains array follows set iteration order, which is the JVM's to choose; assert
        // membership there, and pin the exact bytes of the single-domain lines.
        String multi = lines.get(0);
        assertTrue(multi.startsWith("{\"h\":\"h1\",\"op\":\"bradley.SCREENING_ZERO\",\"d\":\"d1\","
                        + "\"file\":\"src/Fixture.java\",\"line\":10,\"desc\":\"replaced 0 with 1\","
                        + "\"domains\":["),
                "the record leads with the key triple, location and the mutation's own description");
        assertTrue(multi.contains("\"payments\"") && multi.contains("\"critical\""),
                "both conferred domains appear in the array");
        assertTrue(multi.endsWith("],\"acknowledgement\":{\"element\":null,\"text\":\"\","
                        + "\"domains\":[]},\"remediation\":{\"action\":\"write a test\","
                        + "\"reason\":\"taxonomy SURVIVED\"}}"),
                "an unacknowledged finding carries a null element, empty text/domains and its remediation");
        assertEquals("{\"h\":\"h2\",\"op\":\"bradley.FIELD_WRITES\",\"d\":\"d2\","
                        + "\"file\":\"src/Other.java\",\"line\":20,\"desc\":\"removed write to <field>\","
                        + "\"domains\":[],\"acknowledgement\":{\"element\":null,\"text\":\"\",\"domains\":[]},"
                        + "\"remediation\":{\"action\":\"write a test\",\"reason\":"
                        + "\"no taxonomy classification for status KILLED: default to the safe action\"}}",
                lines.get(1), "the killed, ungrouped finding is a full record with an empty array");
        assertEquals("{\"h\":\"h3\",\"op\":\"bradley.SCREENING_ZERO\",\"d\":\"d3\","
                        + "\"file\":\"src/Fixture.java\",\"line\":30,\"desc\":\"replaced 0 with 1\","
                        + "\"domains\":[],\"acknowledgement\":{\"element\":\"FixtureTest#acknowledgedIsTouched\","
                        + "\"text\":\"summary figure stays until the redesign\","
                        + "\"domains\":[\"payments\"]},\"remediation\":{\"action\":\"write a test\","
                        + "\"reason\":\"taxonomy SURVIVED\"}}",
                lines.get(2), "an acknowledged finding carries element, text and domains");
    }

    @Test
    void resolveSettingsApplyParamsOverConfigOverDefault(@TempDir Path tempDir) throws Exception {
        // spec: P3.3#O1, P3.3#O2, P3.3#I1, P3.3#I4 — config-only values become the resolved
        // settings when no parameter names them, a parameter wins over the config key, and keys
        // neither channel names stay null (today's behaviour).
        Path file = tempDir.resolve("state.toml");
        Files.write(file, List.of(
                "[history]", "path = \"config-history.jsonl\"",
                "[metrics]", "path = \"config-metrics.jsonl\"", "retention = \"3\"",
                "[coverage]", "path = \"config-coverage.jsonl\"", "retention = \"5\"",
                "[domain]", "fail_threshold = \"payments=1\""));
        ReportConfig config = ReportConfig.load(file);

        var fromConfig = CollectorListenerFactory.resolveSettings(
                null, null, null, null, null, null, config);
        assertEquals("config-history.jsonl", fromConfig.historyPath());
        assertEquals("config-metrics.jsonl", fromConfig.metricsPath());
        assertEquals("3", fromConfig.metricsRetention());
        assertEquals("config-coverage.jsonl", fromConfig.coveragePath());
        assertEquals("5", fromConfig.coverageRetention());
        assertEquals("payments=1", fromConfig.domainFailThreshold());

        // A parameter wins over the config key for every setting it names — each parameter carries
        // a value distinct from its config counterpart, so the precedence is observable per key.
        var fromParam = CollectorListenerFactory.resolveSettings(
                "param-history.jsonl", "param-metrics.jsonl", "9",
                "param-coverage.jsonl", "7", "param-threshold", config);
        assertEquals("param-history.jsonl", fromParam.historyPath(),
                "the parameter wins over the config key");
        assertEquals("param-metrics.jsonl", fromParam.metricsPath());
        assertEquals("9", fromParam.metricsRetention());
        assertEquals("param-coverage.jsonl", fromParam.coveragePath());
        assertEquals("7", fromParam.coverageRetention());
        assertEquals("param-threshold", fromParam.domainFailThreshold());

        Path partial = tempDir.resolve("partial.toml");
        Files.write(partial, List.of("[history]", "path = \"h.jsonl\""));
        var none = CollectorListenerFactory.resolveSettings(
                null, null, null, null, null, null, ReportConfig.load(partial));
        assertEquals("h.jsonl", none.historyPath());
        assertNull(none.metricsPath(), "an unnamed key stays null — today's behaviour");
        assertNull(none.metricsRetention());
        assertNull(none.coveragePath());
        assertNull(none.coverageRetention());
        assertNull(none.domainFailThreshold());
    }

    @Test
    void expandUniverseStandsForTheOperatorsEachSelectedNameResolvesTo() {
        // spec: P8.4#O10 — the annotation sweep validates against the expanded universe: a bare
        // id stands for itself (idempotent for enumerated runs), a group alias for its family.
        assertEquals(Set.of(), CollectorListenerFactory.expandUniverse(null));
        assertEquals(Set.of("bradley.CLOCK_EPOCH"),
                CollectorListenerFactory.expandUniverse(List.of("bradley.CLOCK_EPOCH")));
        Set<String> family =
                CollectorListenerFactory.expandUniverse(List.of("bradley.ENVIRONMENT"));
        assertTrue(family.contains("bradley.ENVIRONMENT"));
        assertTrue(family.containsAll(List.of(
                bradley.pit.env.ClockEpochMutator.ID,
                bradley.pit.env.LocaleTurkishMutator.ID,
                bradley.pit.env.CharsetAsciiMutator.ID,
                bradley.pit.env.CharsetIso88591Mutator.ID,
                bradley.pit.env.EnvMissingMutator.ID)));
        // spec: P8.4#O10 — ALL stands for every registered operator, mutator and group alike.
        Set<String> everything = CollectorListenerFactory.expandUniverse(List.of("ALL"));
        assertTrue(everything.contains("MATH"), "ALL must expand to PIT's own mutators");
        assertTrue(everything.contains("bradley.CLOCK_EPOCH"));
    }

    @Test
    void resolveExclusionsAppliesParamsOverConfigOverDefault(@TempDir Path tempDir) throws Exception {
        // spec: P3.5#O9, P3.5#I6, P3.5#I1 — a config-only exclusion list resolves exactly as the
        // parameter's does, the parameter wins when both name the key, absent is the empty set
        // with a default origin, and both channels flatten comma-separated values in order.
        Path file = tempDir.resolve("exclusions.toml");
        Files.write(file, List.of("[exclusions]", "globs = \"com.config.*,com.other.*\""));
        ReportConfig config = ReportConfig.load(file);

        var fromConfig = CollectorListenerFactory.resolveExclusions(null, config);
        assertEquals(List.of("com.config.*", "com.other.*"), fromConfig.exclusions().patterns());
        assertEquals("config", fromConfig.originKind());
        assertEquals("exclusions.globs", fromConfig.originName());

        // A parameter wins over the config key, and a repeated key's values flatten in order —
        // each value may itself carry a comma-separated list.
        var fromParam = CollectorListenerFactory.resolveExclusions(
                List.of("com.param.*,com.other2.*", "com.third.*"), config);
        assertEquals(List.of("com.param.*", "com.other2.*", "com.third.*"),
                fromParam.exclusions().patterns());
        assertEquals("parameter", fromParam.originKind());
        assertEquals("excludeGlobs", fromParam.originName());

        var neither = CollectorListenerFactory.resolveExclusions(null, ReportConfig.defaults());
        assertTrue(neither.exclusions().isEmpty(), "absent is the empty set");
        assertEquals("default", neither.originKind());
        assertEquals("", neither.originName());

        // A blank entry is the silent failure this item exists to end: it fails at resolution,
        // naming its position — the threshold parser's skip-empty precedent is not followed.
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> CollectorListenerFactory.resolveExclusions(List.of("a.*, "), config));
        assertTrue(blank.getMessage().contains("position 2"), blank.getMessage());
    }

    @Test
    void invalidExclusionParameterFailsAtListenerCreation(@TempDir Path tempDir) {
        // spec: P3.5#O7, P3.5#I4 — a pattern that does not compile fails when the listener is
        // created, before any mutation work, naming the pattern.
        ListenerArguments args = listenerArguments(tempDir).withSetting(new FeatureSetting(
                "bradley", ToggleStatus.ACTIVATE,
                Map.of("excludeGlobs", List.of("~("))));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> new CollectorListenerFactory().getListener(new Properties(), args));
        assertTrue(error.getMessage().contains("~("), error.getMessage());
    }

    @Test
    void emitMetricsWritesOneAggregateLineWithTheRunScoreAndANullCommit(@TempDir Path tempDir)
            throws Exception {
        // spec: P6.6#O1, P6.6#O2, P6.6#O5 — one line per run carrying the run's own score
        // (KILLED ÷ (KILLED + SURVIVED)) and per-status counts; a null commit (git absent) is
        // written as JSON null and the line still succeeds.
        Path metrics = tempDir.resolve("metrics.jsonl");
        ResultCollector collector = new ResultCollector(CollectorListenerFactoryTest::exclusionKeyer,
                AnnotationCoordinator.empty(), testId -> {},
                CollectorListenerFactoryTest::exclusionAddresser);
        collector.handleMutationResult(exclusionClassOf(
                exclusionResult(exclusionMutant("com.example.Foo", "run", 10))));
        collector.handleMutationResult(exclusionClassOf(new MutationResult(
                exclusionMutant("com.example.Bar", "run", 20),
                new MutationStatusTestPair(1, DetectionStatus.SURVIVED, "com.example.T.kills"))));

        CollectorListenerFactory.emitMetrics(collector, 0L, null, metrics.toString(), null);

        List<String> lines = Files.readAllLines(metrics);
        assertEquals(1, lines.size(), "one run appends exactly one line");
        String line = lines.get(0);
        assertTrue(line.contains("\"mutantTotal\":2"), line);
        assertTrue(line.contains("\"score\":0.5"), line);
        assertTrue(line.contains("\"KILLED\":1"), line);
        assertTrue(line.contains("\"SURVIVED\":1"), line);
        assertTrue(line.contains("\"commit\":null"), line);
    }

    @Test
    void theSeriesSurviveAReuseCachePruneToTheLastRun(@TempDir Path tempDir) throws Exception {
        // spec: P6.6 — the series are the aggregate record that survives the reuse cache's N=1
        // prune: two runs append two series lines and two log runs, and pruning the delta log to
        // its last run leaves the series untouched (the series is its own store with its own
        // retention, not a view over the cache).
        Path log = tempDir.resolve("delta.jsonl");
        Path metrics = tempDir.resolve("metrics.jsonl");

        ResultCollector first = new ResultCollector(CollectorListenerFactoryTest::exclusionKeyer,
                AnnotationCoordinator.empty(), testId -> {},
                CollectorListenerFactoryTest::exclusionAddresser);
        first.handleMutationResult(exclusionClassOf(
                exclusionResult(exclusionMutant("com.example.Foo", "run", 10))));
        CollectorListenerFactory.emitDelta(log.toString(), "hash", first, 0L, "c1");
        CollectorListenerFactory.emitMetrics(first, 0L, "c1", metrics.toString(), null);

        ResultCollector second = new ResultCollector(CollectorListenerFactoryTest::exclusionKeyer,
                AnnotationCoordinator.empty(), testId -> {},
                CollectorListenerFactoryTest::exclusionAddresser);
        second.handleMutationResult(exclusionClassOf(
                exclusionResult(exclusionMutant("com.example.Foo", "run", 10))));
        CollectorListenerFactory.emitDelta(log.toString(), "hash", second, 0L, "c2");
        CollectorListenerFactory.emitMetrics(second, 0L, "c2", metrics.toString(), null);

        assertEquals(2, countOccurrences(Files.readString(metrics), "\"timestamp\":"),
                "two runs leave two series lines");

        // The reuse cache's N=1 prune: the log keeps only its last run's records.
        List<String> logLines = Files.readAllLines(log);
        int lastRun = -1;
        for (int i = 0; i < logLines.size(); i++) {
            if (logLines.get(i).startsWith("{\"run\":")) {
                lastRun = i;
            }
        }
        Files.write(log, logLines.subList(lastRun, logLines.size()));
        assertEquals(1, countOccurrences(Files.readString(log), "{\"run\":"),
                "the pruned cache carries exactly one run");

        assertEquals(2, Files.readAllLines(metrics).size(),
                "the series outlive the cache's prune");
    }

    @Test
    void aConfiguredPatternChangeReadsAsRemovedMutantsInTheDeltaLog(@TempDir Path tempDir)
            throws Exception {
        // spec: P3.5#O12 — a run pair over one log: the first (no exclusion) baselines both
        // classes' mutants; the second (the exclusion named through the config channel) leaves
        // the first class's mutant out of the result stream, so the delta carries exactly it as
        // removed — the scope change reads through added/removed, not as a re-baseline.
        Path log = tempDir.resolve("delta.jsonl");
        MutationDetails foo = exclusionMutant("com.example.Foo", "run", 10);
        MutationDetails bar = exclusionMutant("com.example.Bar", "run", 20);

        ResultCollector first = new ResultCollector(CollectorListenerFactoryTest::exclusionKeyer,
                AnnotationCoordinator.empty(), testId -> {},
                CollectorListenerFactoryTest::exclusionAddresser);
        first.handleMutationResult(exclusionClassOf(exclusionResult(foo)));
        first.handleMutationResult(exclusionClassOf(exclusionResult(bar)));
        CollectorListenerFactory.emitDelta(log.toString(), "hash", first, 0L, "c");
        assertFalse(Files.readString(log).contains("\"removed\""),
                "the first run introduces both mutants and removes none");

        ResultCollector second = new ResultCollector(CollectorListenerFactoryTest::exclusionKeyer,
                AnnotationCoordinator.empty(), testId -> {},
                CollectorListenerFactoryTest::exclusionAddresser,
                GlobExclusions.of(List.of("com.example.Foo")));
        second.handleMutationResult(exclusionClassOf(exclusionResult(foo)));
        second.handleMutationResult(exclusionClassOf(exclusionResult(bar)));
        CollectorListenerFactory.emitDelta(log.toString(), "hash", second, 0L, "c");
        String afterSecond = Files.readString(log);

        assertTrue(afterSecond.contains("\"removed\""),
                "the excluded mutant leaves the result stream as a removed mutant");
        assertTrue(afterSecond.contains("h-com.example.Foo#run-10"),
                "the removed record names the excluded mutant's key");
        assertEquals(2, countOccurrences(afterSecond, "\"new\":"),
                "the first run's introductions stand — the second run adds nothing");
        assertEquals(1, countOccurrences(afterSecond, "\"removed\":"),
                "exactly the excluded mutant is removed");
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int i = text.indexOf(needle);
        while (i >= 0) {
            count++;
            i = text.indexOf(needle, i + needle.length());
        }
        return count;
    }

    private static final String EXCLUSION_OP = "bradley.FIELD_WRITES";

    private static MutationDetails exclusionMutant(String className, String methodName, int index) {
        Location location = new Location(ClassName.fromString(className), methodName, "()V");
        return new MutationDetails(new MutationIdentifier(location, index, EXCLUSION_OP),
                "Fixture.java", "desc", 42, 0);
    }

    private static MutationResult exclusionResult(MutationDetails details) {
        return new MutationResult(details,
                new MutationStatusTestPair(1, DetectionStatus.KILLED, "com.example.T.kills"));
    }

    private static ClassMutationResults exclusionClassOf(MutationResult... results) {
        return new ClassMutationResults(Arrays.asList(results));
    }

    private static MutantKey exclusionKeyer(MutationDetails d) {
        return MutantKey.of(
                "h-" + d.getClassName().asJavaName() + "#" + d.getMethod() + "-" + d.getFirstIndex(),
                d.getMutator(), "sig");
    }

    private static Map<MutationDetails, MutantAddress> exclusionAddresser(
            List<MutationDetails> mutants) {
        Map<MutationDetails, MutantAddress> addresses = new HashMap<>();
        for (MutationDetails details : mutants) {
            addresses.put(details, MutantAddress.of(details.getClassName().asJavaName(),
                    details.getMethod(), "()V", 42, EXCLUSION_OP, details.getFirstIndex()));
        }
        return addresses;
    }

    private static ListenerArguments listenerArguments(Path tempDir) {
        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(tempDir.toString()));
        return new ListenerArguments(null, null, null, null, 0L, false, options, List.of());
    }
}

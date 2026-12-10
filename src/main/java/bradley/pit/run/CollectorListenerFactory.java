/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.annotations.StakeLevel;
import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.collect.ResultCollector;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantKey;
import bradley.pit.metrics.CommitDetector;
import bradley.pit.metrics.CoverageAppender;
import bradley.pit.metrics.CoverageEvent;
import bradley.pit.metrics.MetricsAppender;
import bradley.pit.metrics.MetricsEvent;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.SarifWriter;
import bradley.pit.stake.Stake;
import bradley.pit.stake.StakeResolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.MutationResultListenerFactory;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.plugin.Feature;
import org.pitest.plugin.FeatureParameter;

/**
 * The SPI factory that wires the P5.5 collector to the P5.6 keyer, so a PIT run folds its results
 * into Bradley's model and persists them as a baseline. It also wires the P7.1 stake reader, so a
 * killing/covering test's {@code @Stake} significance reaches the findings (and the SARIF level),
 * and the P6.6 series: a {@code metricsPath} appends one aggregate line per run, and a
 * {@code coveragePath} appends one per-class coverage line per run — two independent series, each
 * with its own retention.
 */
public final class CollectorListenerFactory implements MutationResultListenerFactory {

    @Override
    public MutationResultListener getListener(Properties props, ListenerArguments args) {
        ClassPathIndex index = ClassPathIndex.of(
                args.data().getMutationClassPaths().code().stream()
                        .map(ClassName::asJavaName)
                        .collect(Collectors.toList()),
                args.data().getClassPathElements());
        Function<MutationDetails, MutantKey> keyer =
                new BytecodeKeyer(index, new DefaultMutantIdentity());
        Function<String, byte[]> allBytes =
                ClassPathBytes.fromClasspath(args.data().getClassPathElements());
        Function<String, Stake> stakeReader =
                testIdentifier -> StakeResolver.ofTest(testIdentifier, allBytes);
        ResultCollector collector = new ResultCollector(keyer, stakeReader);
        String reportDir = args.data().getReportDir();
        String metricsPath = args.settings().flatMap(s -> s.getString("metricsPath")).orElse(null);
        String metricsRetention =
                args.settings().flatMap(s -> s.getString("metricsRetention")).orElse(null);
        String coveragePath =
                args.settings().flatMap(s -> s.getString("coveragePath")).orElse(null);
        String coverageRetention =
                args.settings().flatMap(s -> s.getString("coverageRetention")).orElse(null);
        long startTime = args.getStartTime();
        return new MutationResultListener() {
            @Override
            public void runStart() {
                collector.runStart();
            }

            @Override
            public void handleMutationResult(ClassMutationResults classResults) {
                collector.handleMutationResult(classResults);
            }

            @Override
            public void runEnd() {
                collector.runEnd();
                if (reportDir != null) {
                    Path baselinePath = Path.of(reportDir, "baseline.jsonl");
                    Path sarifPath = Path.of(reportDir, "bradley.sarif");
                    try {
                        Baseline.of(collector.results()).write(baselinePath);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write baseline " + baselinePath, e);
                    }
                    try {
                        Files.writeString(sarifPath,
                                SarifWriter.write(collector.findings(), "bradley"),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write sarif " + sarifPath, e);
                    }
                }
                String commit = CommitDetector.current(Path.of("."));
                emitMetrics(args, collector, startTime, commit, metricsPath, metricsRetention);
                emitCoverage(args, commit, coveragePath, coverageRetention);
                failOnCritical(collector.findings());
            }
        };
    }

    /** Appends the run's aggregate mutation metrics, if a path was named (P6.6 O6). */
    static void emitMetrics(ListenerArguments args, ResultCollector collector, long startTime,
            String commit, String metricsPath, String metricsRetention) {
        if (metricsPath == null) {
            return;
        }
        List<MutationFinding> findings = collector.findings();
        Map<MutantStatus, Integer> statuses = new LinkedHashMap<>();
        for (MutationFinding finding : findings) {
            statuses.merge(finding.status(), 1, Integer::sum);
        }
        MetricsEvent event = MetricsEvent.of(
                Instant.now().toString(),
                commit,
                System.currentTimeMillis() - startTime,
                collector.score(),
                statuses);
        try {
            MetricsAppender.append(Path.of(metricsPath), event, metricsRetention);
        } catch (IOException e) {
            throw new IllegalStateException("could not write metrics " + metricsPath, e);
        }
    }

    /** Appends one per-class coverage line per covered target class, if a path was named (P6.6 O8). */
    static void emitCoverage(ListenerArguments args, String commit, String coveragePath,
            String coverageRetention) {
        if (coveragePath == null) {
            return;
        }
        String timestamp = Instant.now().toString();
        try {
            for (ClassName cls : args.data().getMutationClassPaths().code()) {
                Set<ClassLine> covered = args.getCoverage().getCoveredLines(cls);
                if (covered.isEmpty()) {
                    continue;
                }
                ClassLines lines = args.getCoverage().getCodeLinesForClass(cls);
                if (lines == null) {
                    continue;
                }
                CoverageEvent event = CoverageEvent.of(timestamp, commit, cls.asJavaName(),
                        covered.size(),
                        lines.getNumberOfCodeLines());
                CoverageAppender.append(Path.of(coveragePath), event, coverageRetention);
            }
        } catch (IOException e) {
            throw new IllegalStateException("could not write coverage " + coveragePath, e);
        }
    }

    /** Fails the run once a CRITICAL finding exists, after every mutant has been processed (O7). */
    static void failOnCritical(List<MutationFinding> findings) {
        if (StakeResolver.failsBuild(
                findings.stream().map(f -> f.stake().level()).collect(Collectors.toList()))) {
            throw new IllegalStateException("a CRITICAL @Stake finding failed the run");
        }
    }

    @Override
    public String name() {
        return "bradley";
    }

    @Override
    public String description() {
        return "bradley mutant result collector";
    }

    @Override
    public Feature provides() {
        return Feature.named("bradley")
                .withOnByDefault(true)
                .withDescription(description())
                .withParameter(FeatureParameter.named("metricsPath")
                        .withDescription("append-only mutation-metrics file, one JSON line per run; absent = no metrics"))
                .withParameter(FeatureParameter.named("metricsRetention")
                        .withDescription("mutation-series retention: \"N\" events or \"Nd\" days; absent = unbounded"))
                .withParameter(FeatureParameter.named("coveragePath")
                        .withDescription("append-only coverage file, one JSON line per covered class; absent = no coverage series"))
                .withParameter(FeatureParameter.named("coverageRetention")
                        .withDescription("coverage-series retention: \"N\" events or \"Nd\" days; absent = unbounded"));
    }
}

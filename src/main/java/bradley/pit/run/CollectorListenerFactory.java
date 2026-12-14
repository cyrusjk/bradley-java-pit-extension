/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.collect.ResultCollector;
import bradley.pit.domain.DomainHandler;
import bradley.pit.domain.DomainPackageReader;
import bradley.pit.history.ConfigHash;
import bradley.pit.history.DeltaLog;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.Json;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunDelta;
import bradley.pit.history.RunHeader;
import bradley.pit.history.RunSnapshot;
import bradley.pit.history.TransitionComputation;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantAddressResolver;
import bradley.pit.identity.MutantKey;
import bradley.pit.metrics.CommitDetector;
import bradley.pit.metrics.CoverageAppender;
import bradley.pit.metrics.CoverageEvent;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.ReportWriter;
import bradley.pit.report.SarifWriter;
import bradley.pit.stake.StakeHandler;
import bradley.pit.stake.StakeResolver;
import bradley.pit.survivable.MutatorNameValidator;
import bradley.pit.survivable.ResultTimeNameCheck;
import bradley.pit.survivable.SurvivableHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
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
 * the P6.6 coverage series ({@code coveragePath}), and the P4.1 delta log ({@code historyPath}):
 * the run computes its delta against the log's own prior state and appends it, making the log the
 * single source of truth for mutant results.
 */
public final class CollectorListenerFactory implements MutationResultListenerFactory {

    private static final String TOOL = "bradley";

    @Override
    public MutationResultListener getListener(Properties props, ListenerArguments args) {
        ClassPathIndex index = ClassPathIndex.of(
                args.data().getMutationClassPaths().code().stream()
                        .map(ClassName::asJavaName)
                        .collect(Collectors.toList()),
                args.data().getClassPathElements());
        DefaultMutantIdentity identity = new DefaultMutantIdentity();
        Function<MutationDetails, MutantKey> keyer = new BytecodeKeyer(index, identity);
        Function<List<MutationDetails>, Map<MutationDetails, MutantAddress>> addresser =
                mutants -> MutantAddressResolver.resolve(identity, mutants);
        Function<String, byte[]> allBytes =
                ClassPathBytes.fromClasspath(args.data().getClassPathElements());
        Collection<String> configuredMutators = args.data().getMutators();
        Set<String> universe =
                null == configuredMutators ? Set.of() : new HashSet<>(configuredMutators);
        Set<String> sweptTestClasses = args.data().getMutationClassPaths().test().stream()
                .map(ClassName::asJavaName)
                .collect(Collectors.toSet());
        ResultTimeNameCheck nameCheck =
                new ResultTimeNameCheck(sweptTestClasses, universe, allBytes);
        DomainPackageReader packageReader = new DomainPackageReader(allBytes);
        AnnotationCoordinator coordinator =
                new AnnotationCoordinator(
                        List.of(new StakeHandler(), new SurvivableHandler(packageReader),
                                new DomainHandler(packageReader)),
                        allBytes);
        ResultCollector collector =
                new ResultCollector(keyer, coordinator, nameCheck::check, addresser);
        String reportDir = args.data().getReportDir();
        String coveragePath =
                args.settings().flatMap(s -> s.getString("coveragePath")).orElse(null);
        String coverageRetention =
                args.settings().flatMap(s -> s.getString("coverageRetention")).orElse(null);
        String historyPath =
                args.settings().flatMap(s -> s.getString("historyPath")).orElse(null);
        String domainFailThreshold =
                args.settings().flatMap(s -> s.getString("domainFailThreshold")).orElse(null);
        String configHash = ConfigHash.of(args.data().getMutators(), args.data().getFeatures());
        long startTime = args.getStartTime();
        return new MutationResultListener() {
            @Override
            public void runStart() {
                collector.runStart();
                sweepTestNames(args.data().getMutationClassPaths().test(), allBytes, universe);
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
                        Baseline.of(collector.getResults()).write(baselinePath);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write baseline " + baselinePath, e);
                    }
                    try {
                        Files.writeString(sarifPath,
                                SarifWriter.write(collector.getFindings(), TOOL),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write sarif " + sarifPath, e);
                    }
                    Path findingsPath = Path.of(reportDir, "findings.jsonl");
                    try {
                        Files.writeString(findingsPath, renderFindings(collector.getFindings()),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write findings " + findingsPath, e);
                    }
                    Path reportPath = Path.of(reportDir, "bradley-report.html");
                    try {
                        Files.writeString(reportPath, ReportWriter.write(collector.getFindings(),
                                null == historyPath ? null : Path.of(historyPath)),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write report " + reportPath, e);
                    }
                }
                String commit = CommitDetector.current(Path.of("."));
                emitCoverage(args, commit, coveragePath, coverageRetention);
                emitDelta(historyPath, configHash, collector, startTime, commit);
                failOnCritical(collector.getFindings());
                failOnDomainThreshold(collector.getFindings(), domainFailThreshold);
            }
        };
    }

    /**
     * Renders every finding as one JSON line: the per-mutant record a report writer consumes — its
     * identity, source location, the mutation's own description, and the domains its owning tests
     * confer. The SARIF carries only the non-killed subset; this carries all of them.
     */
    static String renderFindings(List<MutationFinding> findings) {
        StringBuilder sb = new StringBuilder();
        for (MutationFinding finding : findings) {
            MutantKey key = finding.getKey();
            sb.append("{\"h\":").append(Json.quote(key.getMethodContentHash()))
                    .append(",\"op\":").append(Json.quote(key.getOperatorId()))
                    .append(",\"d\":").append(Json.quote(key.getDeltaSignature()))
                    .append(",\"file\":").append(Json.quote(finding.getFile()))
                    .append(",\"line\":").append(finding.getLine())
                    .append(",\"desc\":").append(Json.quote(finding.getDescription()))
                    .append(",\"domains\":[");
            boolean first = true;
            for (String domain : finding.getDomains()) {
                sb.append(first ? "" : ",").append(Json.quote(domain));
                first = false;
            }
            sb.append("]}\n");
        }
        return sb.toString();
    }

    /**
     * Appends the run's delta to the log, computing it against the log's own prior state (P4.1 O10).
     * The first run is a re-baseline (everything new); a config change is a re-baseline; otherwise
     * the run is diffed as transitions, new mutants, and removed mutants.
     */
    static void emitDelta(String historyPath, String configHash, ResultCollector collector,
            long startTime, String commit) {
        if (historyPath == null || configHash == null) {
            return;
        }
        Path path = Path.of(historyPath);
        Map<MutantKey, MutantResult> current = collector.getResults();
        Map<MutantKey, MutantAddress> addresses = collector.getAddresses();

        String previousConfigHash = null;
        Map<MutantKey, MutantResult> previous = Map.of();
        Map<MutantKey, MutantRef> previousRefs = Map.of();
        String baseCommit = null;
        if (Files.exists(path)) {
            HistoryStore store = HistoryStore.load(path);
            if (!store.getRuns().isEmpty()) {
                RunSnapshot last = store.snapshot(store.getRuns().size() - 1);
                previousConfigHash = last.getHeader().getConfigHash();
                previous = last.getResults();
                previousRefs = store.getRefs();
                baseCommit = last.getHeader().getCommit();
            }
        }

        RunDelta delta = TransitionComputation.compute(
                previousConfigHash, configHash, previous, current, addresses, previousRefs);
        RunHeader header = RunHeader.of(
                UUID.randomUUID().toString(),
                commit,
                baseCommit,
                configHash,
                1,
                TOOL,
                System.currentTimeMillis() - startTime,
                Instant.now().toString());
        DeltaLog.append(path, header, delta.getTransitions(), delta.getNewMutants(), delta.getRemoved());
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
                findings.stream().map(f -> f.getStake().getLevel()).collect(Collectors.toList()))) {
            throw new IllegalStateException("a CRITICAL @Stake finding failed the run");
        }
    }

    /**
     * Fails the run when a domain's survivor count exceeds its threshold (P7.3 O7/O8). The
     * threshold is a map of domain name → maximum survivor count, e.g. {@code payments=2,critical=1}.
     * A domain whose survivor count exceeds its threshold fails the run, naming the domain and its
     * threshold. Absent = no domain gating (P7.3 O9).
     */
    static void failOnDomainThreshold(List<MutationFinding> findings, String thresholdSpec) {
        if (null == thresholdSpec || thresholdSpec.isEmpty()) {
            return;
        }
        Map<String, Integer> thresholds = parseThresholds(thresholdSpec);
        Map<String, Integer> survivorCounts = new LinkedHashMap<>();
        for (MutationFinding finding : findings) {
            if (finding.getStatus() != MutantStatus.SURVIVED) {
                continue;
            }
            for (String domain : finding.getDomains()) {
                survivorCounts.merge(domain, 1, Integer::sum);
            }
        }
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : thresholds.entrySet()) {
            int count = survivorCounts.getOrDefault(entry.getKey(), 0);
            if (count > entry.getValue()) {
                violations.add(entry.getKey() + ": " + count + " survivors > threshold "
                        + entry.getValue());
            }
        }
        if (!violations.isEmpty()) {
            throw new IllegalStateException(
                    "domain survivor thresholds exceeded: " + String.join("; ", violations));
        }
    }

    /** Parses a threshold spec ({@code domain=count[,domain=count]}) into a map. */
    static Map<String, Integer> parseThresholds(String spec) {
        Map<String, Integer> thresholds = new LinkedHashMap<>();
        for (String pair : spec.split(",", -1)) {
            String trimmed = pair.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq < 0) {
                throw new IllegalArgumentException(
                        "domainFailThreshold entry is not domain=count: " + trimmed);
            }
            String domain = trimmed.substring(0, eq).trim();
            String value = trimmed.substring(eq + 1).trim();
            try {
                thresholds.put(domain, Integer.parseInt(value));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException(
                        "domainFailThreshold value is not an integer: " + domain + "=" + value, e);
            }
        }
        return thresholds;
    }

    /**
     * Validates every supplied test class's annotation mutator names before any mutation work
     * (P7.2 O6): one error naming every improper name, thrown from the run-start hook.
     */
    static void sweepTestNames(
            Collection<ClassName> testClasses,
            Function<String, byte[]> allBytes,
            Set<String> universe) {
        Map<String, byte[]> byName = new LinkedHashMap<>();
        for (ClassName testClass : testClasses) {
            String name = testClass.asJavaName();
            byte[] bytes = allBytes.apply(name);
            if (null != bytes) {
                byName.put(name, bytes);
            }
        }
        MutatorNameValidator.sweepNames(byName, universe);
    }

    @Override
    public String name() {
        return TOOL;
    }

    @Override
    public String description() {
        return TOOL + " mutant result collector";
    }

    @Override
    public Feature provides() {
        return Feature.named(TOOL)
                .withOnByDefault(true)
                .withDescription(description())
                .withParameter(FeatureParameter.named("coveragePath")
                        .withDescription("append-only coverage file, one JSON line per covered class; absent = no coverage series"))
                .withParameter(FeatureParameter.named("coverageRetention")
                        .withDescription("coverage-series retention: \"N\" events or \"Nd\" days; absent = unbounded"))
                .withParameter(FeatureParameter.named("historyPath")
                        .withDescription("append-only delta log, the single source of truth for mutant results; absent = no delta log"))
                .withParameter(FeatureParameter.named("domainFailThreshold")
                        .withDescription("per-domain survivor thresholds: domain=count[,domain=count]; a domain exceeding its count fails the run; absent = no domain gating"));
    }
}

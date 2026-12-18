/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.annotations.StakeLevel;
import bradley.pit.accesspath.AccessPathResolver;
import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.collect.GlobExclusions;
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
import bradley.pit.metrics.MetricsAppender;
import bradley.pit.metrics.MetricsEvent;
import bradley.pit.profile.ProfilesConfig;
import bradley.pit.profile.ProfilesGroup;
import bradley.pit.report.ClassCoverage;
import bradley.pit.report.ExplainPolicy;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.ReportConfig;
import bradley.pit.report.ReportWriter;
import bradley.pit.report.Remediation;
import bradley.pit.report.SarifWriter;
import bradley.pit.report.Taxonomy;
import bradley.pit.report.TabData;
import bradley.pit.stake.StakeHandler;
import bradley.pit.stake.StakeResolver;
import bradley.pit.survivable.MutatorNameValidator;
import bradley.pit.survivable.ResultTimeNameCheck;
import bradley.pit.survivable.SurvivableAcknowledgement;
import bradley.pit.survivable.SurvivableHandler;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.MutationResultListenerFactory;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.Mutator;
import org.pitest.plugin.Feature;
import org.pitest.plugin.FeatureParameter;

/**
 * The SPI factory that wires the P5.5 collector to the P5.6 keyer, so a PIT run folds its results
 * into Bradley's model and persists them as a baseline. It also wires the P7.1 stake reader, so a
 * killing/covering test's {@code @Stake} significance reaches the findings (and the SARIF level),
 * the P6.6 coverage series ({@code coveragePath}), the P6.6 mutation series ({@code metricsPath}),
 * the P4.1 delta log ({@code historyPath}), and
 * the P3.5 glob exclusions ({@code excludeGlobs}): the run computes its delta against the log's
 * own prior state and appends it, making the log the single source of truth for mutant results.
 */
@Slf4j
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
        Set<String> universe = expandUniverse(configuredMutators);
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
        String reportDir = args.data().getReportDir();
        String configPath =
                args.settings().flatMap(s -> s.getString("configPath")).orElse(null);
        ReportConfig baseConfig =
                null == configPath ? ReportConfig.defaults() : ReportConfig.load(Path.of(configPath));
        ReportConfig reportConfig = applyProfile(baseConfig, configuredMutators);
        ExplainPolicy explain = ExplainPolicy.resolve(
                args.settings().flatMap(s -> s.getString("explainConsole")).orElse(null),
                args.settings().flatMap(s -> s.getString("explainPath")).orElse(null),
                args.settings().flatMap(s -> s.getString("explainDisabled")).orElse(null),
                reportConfig,
                reportDir);
        Path outputDir = reportConfig.outputDir(reportDir);
        RunSettings settings = resolveSettings(
                args.settings().flatMap(s -> s.getString("historyPath")).orElse(null),
                args.settings().flatMap(s -> s.getString("metricsPath")).orElse(null),
                args.settings().flatMap(s -> s.getString("metricsRetention")).orElse(null),
                args.settings().flatMap(s -> s.getString("coveragePath")).orElse(null),
                args.settings().flatMap(s -> s.getString("coverageRetention")).orElse(null),
                args.settings().flatMap(s -> s.getString("domainFailThreshold")).orElse(null),
                reportConfig);
        String historyPath = settings.historyPath();
        String metricsPath = settings.metricsPath();
        String metricsRetention = settings.metricsRetention();
        String coveragePath = settings.coveragePath();
        String coverageRetention = settings.coverageRetention();
        String domainFailThreshold = settings.domainFailThreshold();
        // The exclusion patterns resolve params > config > default and compile here — before any
        // mutation work — so a blank or unusable pattern fails loudly naming it (contract P3.5).
        ExclusionSettings exclusionSettings = resolveExclusions(
                args.settings().map(s -> s.getList("excludeGlobs")).orElse(null), reportConfig);
        AccessPathResolver accessPath = accessPathResolver(args, allBytes);
        ResultCollector collector =
                new ResultCollector(keyer, coordinator, nameCheck::check, addresser,
                        exclusionSettings.exclusions(), accessPath);
        String configHash = ConfigHash.of(args.data().getMutators(), args.data().getFeatures());
        long startTime = args.getStartTime();
        return new MutationResultListener() {
            @Override
            public void runStart() {
                log.debug("Starting mutation analysis: {} threads",
                        args.data().getNumberOfThreads());
                log.debug("Report directory: {}", outputDir);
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
                log.debug("Mutant count: {}", collector.getResults().size());
                if (outputDir != null) {
                    try {
                        Files.createDirectories(outputDir);
                    } catch (IOException e) {
                        throw new IllegalStateException(
                                "could not create output directory " + outputDir, e);
                    }
                    Path baselinePath = outputDir.resolve(reportConfig.baselineFile());
                    try {
                        Baseline.of(collector.getResults()).write(baselinePath);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write baseline " + baselinePath, e);
                    }
                    if (reportConfig.sarif()) {
                        Path sarifPath = outputDir.resolve(reportConfig.sarifFile());
                        try {
                            Files.writeString(sarifPath,
                                    SarifWriter.write(collector.getFindings(), TOOL),
                                    StandardCharsets.UTF_8);
                        } catch (IOException e) {
                            throw new IllegalStateException("could not write sarif " + sarifPath, e);
                        }
                    }
                    Path findingsPath = outputDir.resolve(reportConfig.findingsFile());
                    try {
                        Files.writeString(findingsPath, renderFindings(collector.getFindings()),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write findings " + findingsPath, e);
                    }
                    Path reportPath = outputDir.resolve(reportConfig.reportFile());
                    log.debug("Writing report to {}", reportPath);
                    TabData tabData = buildTabData(
                            args, collector, coveragePath, historyPath, configHash);
                    try {
                        Files.writeString(reportPath, ReportWriter.write(collector.getFindings(),
                                null == historyPath ? null : Path.of(historyPath), reportConfig,
                                exclusionSettings.exclusions().patterns(),
                                collector.getExclusions(), tabData),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write report " + reportPath, e);
                    }
                }
                if (explain.writesTrace()) {
                    writeTrace(explain, collector, exclusionSettings);
                }
                if (explain.consoleLogging()) {
                    printExplain(explain);
                }
                String commit = CommitDetector.current(Path.of("."));
                emitMetrics(collector, startTime, commit, metricsPath, metricsRetention);
                emitCoverage(args, commit, coveragePath, coverageRetention);
                emitDelta(historyPath, configHash, collector, startTime, commit);
                failOnCritical(collector.getFindings());
                failOnDomainThreshold(collector.getFindings(), domainFailThreshold);
            }
        };
    }

    /**
     * Overlays the selected profile on the base config (contract P8.5): a selected profile's
     * explicit keys win, unnamed keys fall through to the configPath file or default. At most one
     * profile may be selected; two fail loudly naming both before any mutation work.
     */
    static ReportConfig applyProfile(
            ReportConfig base, @Nullable Collection<String> configuredMutators) {
        String profilesPath = System.getProperty(ProfilesGroup.PROPERTY);
        if (null == profilesPath) {
            return base;
        }
        if (profilesPath.isBlank()) {
            throw new IllegalArgumentException(
                    "profiles: property " + ProfilesGroup.PROPERTY + " is blank");
        }
        ProfilesConfig profiles = ProfilesConfig.load(Path.of(profilesPath));
        List<String> selected = profiles.profileNamesIn(configuredMutators);
        if (selected.size() > 1) {
            throw new IllegalArgumentException(
                    "profiles: select at most one profile per run, got: "
                            + String.join(", ", selected));
        }
        if (selected.isEmpty()) {
            return base;
        }
        ProfilesConfig.Profile profile = profiles.profile(selected.get(0));
        if (null == profile) {
            throw new IllegalStateException("profile '" + selected.get(0) + "' vanished");
        }
        return base.overlay(profile.config());
    }

    /**
     * The state and gating settings a run resolves from its feature parameters, then the config
     * file (contract P3.3): a parameter wins over the config key, the config key over the shipped
     * default. Each value is {@code null} when neither names it — the pre-P3.3 behaviour.
     */
    static final class RunSettings {
        private final @Nullable String historyPath;
        private final @Nullable String metricsPath;
        private final @Nullable String metricsRetention;
        private final @Nullable String coveragePath;
        private final @Nullable String coverageRetention;
        private final @Nullable String domainFailThreshold;

        private RunSettings(
                @Nullable String historyPath, @Nullable String metricsPath,
                @Nullable String metricsRetention, @Nullable String coveragePath,
                @Nullable String coverageRetention, @Nullable String domainFailThreshold) {
            this.historyPath = historyPath;
            this.metricsPath = metricsPath;
            this.metricsRetention = metricsRetention;
            this.coveragePath = coveragePath;
            this.coverageRetention = coverageRetention;
            this.domainFailThreshold = domainFailThreshold;
        }

        @Nullable String historyPath() {
            return historyPath;
        }

        @Nullable String metricsPath() {
            return metricsPath;
        }

        @Nullable String metricsRetention() {
            return metricsRetention;
        }

        @Nullable String coveragePath() {
            return coveragePath;
        }

        @Nullable String coverageRetention() {
            return coverageRetention;
        }

        @Nullable String domainFailThreshold() {
            return domainFailThreshold;
        }
    }

    /**
     * Resolves the state and gating settings: a feature parameter wins over the config key, the
     * config key over the shipped default (contract P3.3, params &gt; config &gt; default).
     */
    static RunSettings resolveSettings(
            @Nullable String historyParam, @Nullable String metricsPathParam,
            @Nullable String metricsRetentionParam, @Nullable String coverageParam,
            @Nullable String retentionParam, @Nullable String thresholdParam,
            ReportConfig config) {
        return new RunSettings(
                firstOf(historyParam, config.historyPath()),
                firstOf(metricsPathParam, config.metricsPath()),
                firstOf(metricsRetentionParam, config.metricsRetention()),
                firstOf(coverageParam, config.coveragePath()),
                firstOf(retentionParam, config.coverageRetention()),
                firstOf(thresholdParam, config.domainFailThreshold()));
    }

    private static @Nullable String firstOf(@Nullable String param, @Nullable String configValue) {
        return null != param ? param : configValue;
    }

    /**
     * The resolved exclusion pattern set with its origin (contract P3.5): a feature parameter wins
     * over the config key, the config key over the shipped default (no patterns). The parameter
     * channel's value list is flattened in order — each value may itself carry a comma-separated
     * list — and the config value is split on commas the same way.
     */
    static final class ExclusionSettings {
        private final GlobExclusions exclusions;
        private final String originKind;
        private final String originName;

        private ExclusionSettings(
                GlobExclusions exclusions, String originKind, String originName) {
            this.exclusions = exclusions;
            this.originKind = originKind;
            this.originName = originName;
        }

        GlobExclusions exclusions() {
            return exclusions;
        }

        String originKind() {
            return originKind;
        }

        String originName() {
            return originName;
        }
    }

    /**
     * Resolves the exclusion patterns: a feature parameter wins over the config key, the config
     * key over the shipped default (params &gt; config &gt; default). A blank pattern or one the
     * dialect cannot compile fails here, naming the pattern and its position — before any mutation
     * work.
     */
    static ExclusionSettings resolveExclusions(
            @Nullable List<String> paramValues, ReportConfig config) {
        if (null != paramValues) {
            return new ExclusionSettings(
                    GlobExclusions.of(flattenGlobs(paramValues)), "parameter", "excludeGlobs");
        }
        @Nullable String configValue = config.exclusionGlobs();
        if (null != configValue) {
            return new ExclusionSettings(
                    GlobExclusions.of(flattenGlobs(List.of(configValue))),
                    "config", "exclusions.globs");
        }
        return new ExclusionSettings(GlobExclusions.none(), "default", "");
    }

    /** Splits every value on commas and trims each entry; the pattern grammar fails where consumed. */
    private static List<String> flattenGlobs(List<String> values) {
        List<String> out = new ArrayList<>();
        for (String value : values) {
            for (String part : value.split(",", -1)) {
                out.add(part.trim());
            }
        }
        return out;
    }

    /**
     * The run's access-path model (contract P8.6): the resolver reads the mutated and test
     * classes plus every directory class on the classpath, so the field-read fact covers every
     * analysed class. Built once per listener, before any mutation work.
     */
    static AccessPathResolver accessPathResolver(
            ListenerArguments args, Function<String, byte[]> allBytes) {
        Set<String> analysed = new LinkedHashSet<>();
        for (ClassName cls : args.data().getMutationClassPaths().code()) {
            analysed.add(cls.asJavaName());
        }
        for (ClassName cls : args.data().getMutationClassPaths().test()) {
            analysed.add(cls.asJavaName());
        }
        analysed.addAll(ClassPathIndex.directoryClassNames(args.data().getClassPathElements()));
        return new AccessPathResolver(allBytes, analysed);
    }

    /**
     * The run's operator universe for annotation validation (P7.2), expanded through the mutator
     * registry (P8.4): a selected name stands for itself and for the operators it resolves to — a
     * set name expands to its members, a group alias to its family, {@code ALL} to everything. A
     * bare operator id resolves to itself, so the expansion is idempotent for enumerated runs.
     */
    static Set<String> expandUniverse(@Nullable Collection<String> configuredMutators) {
        if (null == configuredMutators) {
            return new HashSet<>();
        }
        Set<String> universe = new HashSet<>();
        for (String name : configuredMutators) {
            universe.add(name);
            if ("ALL".equals(name)) {
                for (MethodMutatorFactory factory : Mutator.all()) {
                    universe.add(factory.getName());
                }
            } else {
                for (MethodMutatorFactory factory : Mutator.byName(name)) {
                    universe.add(factory.getName());
                }
            }
        }
        return universe;
    }

    /**
     * Renders every finding as one JSON line: the per-mutant record a report writer consumes — its
     * identity, source location, the mutation's own description, the domains its owning tests
     * confer, and the {@code @Survivable} acknowledgement covering it ({@code element} null, empty
     * text and empty domains when unacknowledged). The SARIF carries only the non-killed subset;
     * this carries all of them.
     */
    static String renderFindings(List<MutationFinding> findings) {
        StringBuilder sb = new StringBuilder();
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(findings);
        for (MutationFinding finding : findings) {
            MutantKey key = finding.getKey();
            SurvivableAcknowledgement ack = finding.getAcknowledgement();
            Remediation remediation = Taxonomy.remediation(finding, duplicates);
            sb.append("{\"h\":").append(Json.quote(key.getMethodContentHash()))
                    .append(",\"op\":").append(Json.quote(key.getOperatorId()))
                    .append(",\"d\":").append(Json.quote(key.getDeltaSignature()))
                    .append(",\"file\":").append(Json.quote(finding.getFile()))
                    .append(",\"line\":").append(finding.getLine())
                    .append(",\"desc\":").append(Json.quote(finding.getDescription()))
                    .append(",\"domains\":[");
            appendStringArray(sb, finding.getDomains());
            sb.append("],\"acknowledgement\":{\"element\":")
                    .append(null == ack ? "null" : Json.quote(ack.getElement()))
                    .append(",\"text\":").append(Json.quote(null == ack ? "" : ack.getText()))
                    .append(",\"domains\":[");
            appendStringArray(sb, null == ack ? Set.of() : ack.getDomains());
            sb.append("]},\"remediation\":{\"action\":")
                    .append(Json.quote(remediation.getAction()))
                    .append(",\"reason\":").append(Json.quote(remediation.getReason())).append("}}\n");
        }
        return sb.toString();
    }

    private static void appendStringArray(StringBuilder sb, Set<String> values) {
        boolean first = true;
        for (String value : values) {
            sb.append(first ? "" : ",").append(Json.quote(value));
            first = false;
        }
    }

    /**
     * The R5 tab inputs, resolved before the report is written: the per-class coverage with the
     * source the run's locator can find, the findings grouped by the class they mutate (via the
     * resolved addresses — a finding without one has no class to hang on), the coverage series
     * path, and the current run's delta against the log's last recorded state. The delta here is
     * the same computation {@link #emitDelta} performs for the append; the report reads it
     * before the append lands, exactly as the P8.3 bars read the log before the current run's
     * records exist.
     */
    static TabData buildTabData(
            ListenerArguments args, ResultCollector collector,
            @Nullable String coverageSeriesPath, @Nullable String historyPath,
            String configHash) {
        List<ClassCoverage> coverage = new ArrayList<>();
        List<ClassName> classes = new ArrayList<>(args.data().getMutationClassPaths().code());
        classes.sort(Comparator.comparing(ClassName::asJavaName));
        for (ClassName cls : classes) {
            ClassLines lines = args.getCoverage().getCodeLinesForClass(cls);
            if (null == lines || lines.asList().isEmpty()) {
                continue;
            }
            List<Integer> codeLines = new ArrayList<>();
            for (ClassLine line : lines.asList()) {
                codeLines.add(line.getLineNumber());
            }
            Set<Integer> coveredLines = new HashSet<>();
            for (ClassLine line : args.getCoverage().getCoveredLines(cls)) {
                coveredLines.add(line.getLineNumber());
            }
            coverage.add(ClassCoverage.of(
                    cls.asJavaName(), locateSourceLines(args, cls.asJavaName()),
                    codeLines, coveredLines));
        }
        Map<String, List<MutationFinding>> findingsByClass = new TreeMap<>();
        Map<MutantKey, MutantAddress> addresses = collector.getAddresses();
        for (MutationFinding finding : collector.getFindings()) {
            MutantAddress address = addresses.get(finding.getKey());
            if (null == address) {
                continue;
            }
            findingsByClass.computeIfAbsent(address.getClassName(), k -> new ArrayList<>())
                    .add(finding);
        }
        RunDelta currentDelta = computeDelta(historyPath, configHash, collector);
        return TabData.of(coverage, findingsByClass, coverageSeriesPath, currentDelta);
    }

    /**
     * The current run's delta against the delta log's last recorded state, or null when no log is
     * wired, the log is absent or unreadable, or the log holds no run yet. Best effort — the same
     * failure behaviour as the P8.3 bar window.
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the best-effort read is the contract
    static @Nullable RunDelta computeDelta(
            @Nullable String historyPath, String configHash, ResultCollector collector) {
        if (null == historyPath || null == configHash) {
            return null;
        }
        Path path = Path.of(historyPath);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            HistoryStore store = HistoryStore.load(path);
            if (store.getRuns().isEmpty()) {
                return null;
            }
            RunSnapshot last = store.snapshot(store.getRuns().size() - 1);
            return TransitionComputation.compute(
                    last.getHeader().getConfigHash(), configHash,
                    last.getResults(), collector.getResults(),
                    collector.getAddresses(), store.getRefs());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * The class's source lines through the run's own source locator (contract R5 — the shipped
     * coverage channel, not a re-scan), or null when the locator finds nothing: the Coverage tab
     * then renders line numbers only, never a guess. The null is the contract — an empty list
     * would mean "located, and empty", which the tree must not confuse.
     */
    @SuppressWarnings({"PMD.AvoidCatchingGenericException", "PMD.ReturnEmptyCollectionRatherThanNull"})
    private static @Nullable List<String> locateSourceLines(ListenerArguments args, String className) {
        if (null == args.getLocator()) {
            return null;
        }
        try {
            List<String> sourceDirs = new ArrayList<>();
            for (Path dir : args.data().getSourcePaths()) {
                sourceDirs.add(dir.toString());
            }
            Optional<Reader> located =
                    args.getLocator().locate(sourceDirs, sourceFileName(className));
            if (located.isEmpty()) {
                return null;
            }
            try (BufferedReader reader = new BufferedReader(located.get())) {
                return reader.lines().collect(Collectors.toList());
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * PIT's locator matches on the FILE name ({@code searchFromRoot}), not the class name — and a
     * nested class lives in its outer class's file, so the outermost simple name is what it
     * consumes.
     */
    private static String sourceFileName(String className) {
        String name = className;
        int dot = name.lastIndexOf('.');
        if (dot >= 0) {
            name = name.substring(dot + 1);
        }
        int dollar = name.indexOf('$');
        if (dollar >= 0) {
            name = name.substring(0, dollar);
        }
        return name + ".java";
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

    /**
     * The explain console channel (P3.2): the policy block goes to standard out — the channel an
     * operator reads a PIT run on. The direct {@code System.out} use is the point, not an
     * oversight, so the PMD rule is suppressed here and nowhere else.
     */
    @SuppressWarnings("PMD.SystemPrintln") // the console block IS the explain output channel
    static void printExplain(ExplainPolicy explain) {
        System.out.print(explain.console());
    }

    /**
     * Writes the explain trace document (P3.2): the parent directory is created when absent, and
     * the file is written in full. The disable key is resolved before this is called — a
     * disabled trace never reaches here, so a previous trace file stays untouched. The trace
     * carries the P3.5 exclusion records with the origin of the pattern list.
     */
    static void writeTrace(
            ExplainPolicy explain, ResultCollector collector, ExclusionSettings exclusions) {
        Path tracePath = Objects.requireNonNull(explain.tracePath(), "writesTrace implies a path");
        try {
            Path parent = tracePath.getParent();
            if (null != parent) {
                Files.createDirectories(parent);
            }
            Files.writeString(tracePath,
                    explain.trace(collector.getFindings(), collector.getResults(),
                            collector.getExclusions(), exclusions.originKind(),
                            exclusions.originName()),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("could not write explain trace " + tracePath, e);
        }
    }

    /**
     * Appends the run's aggregate mutation metrics line, if a path was named (P6.6, mutation
     * series). The statuses count every finding that occurred; the score is the run's own score —
     * {@code KILLED / (KILLED + SURVIVED)} excluding IGNORABLE findings (P7.1 O8) and acknowledged
     * results (P7.2), the same definition the report and the delta log's snapshot record.
     */
    static void emitMetrics(ResultCollector collector, long startTime,
            String commit, String metricsPath, String metricsRetention) {
        if (null == metricsPath) {
            return;
        }
        Map<MutantStatus, Integer> statuses = new LinkedHashMap<>();
        int killed = 0;
        int survived = 0;
        for (MutationFinding finding : collector.getFindings()) {
            statuses.merge(finding.getStatus(), 1, Integer::sum);
            if (null != finding.getAcknowledgement()) {
                continue;
            }
            if (finding.getStake().getLevel() == StakeLevel.IGNORABLE) {
                continue;
            }
            if (finding.getStatus() == MutantStatus.KILLED) {
                killed++;
            } else if (finding.getStatus() == MutantStatus.SURVIVED) {
                survived++;
            }
        }
        int denominator = killed + survived;
        double score = denominator == 0 ? 0.0 : (double) killed / denominator;
        MetricsEvent event = MetricsEvent.of(Instant.now().toString(), commit,
                System.currentTimeMillis() - startTime, score, statuses);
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
                .withParameter(FeatureParameter.named("metricsPath")
                        .withDescription("append-only mutation-metrics file, one JSON line per run; absent = no metrics series"))
                .withParameter(FeatureParameter.named("metricsRetention")
                        .withDescription("mutation-series retention: \"N\" events or \"Nd\" days; absent = unbounded"))
                .withParameter(FeatureParameter.named("coveragePath")
                        .withDescription("append-only coverage file, one JSON line per covered class; absent = no coverage series"))
                .withParameter(FeatureParameter.named("coverageRetention")
                        .withDescription("coverage-series retention: \"N\" events or \"Nd\" days; absent = unbounded"))
                .withParameter(FeatureParameter.named("historyPath")
                        .withDescription("append-only delta log, the single source of truth for mutant results; absent = no delta log"))
                .withParameter(FeatureParameter.named("domainFailThreshold")
                        .withDescription("per-domain survivor thresholds: domain=count[,domain=count]; a domain exceeding its count fails the run; absent = no domain gating"))
                .withParameter(FeatureParameter.named("configPath")
                        .withDescription("TOML config file for report section switches and output selection; absent = shipped defaults"))
                .withParameter(FeatureParameter.named("explainConsole")
                        .withDescription("console logging of the effective policy: \"true\"/\"false\"; absent = config key or the default (true)"))
                .withParameter(FeatureParameter.named("explainPath")
                        .withDescription("trace file output path for the effective policy and per-mutant provenance; absent = config key or off"))
                .withParameter(FeatureParameter.named("explainDisabled")
                        .withDescription("skip writing the trace file, leaving a previous one untouched: \"true\"/\"false\"; absent = config key or the default (false)"))
                .withParameter(FeatureParameter.named("excludeGlobs")
                        .withDescription("comma-separated glob patterns of excluded mutation targets — dotted class names or Class#method addresses; a matching mutant leaves the derived record with its reason recorded; absent = config key or no exclusion"));
    }
}

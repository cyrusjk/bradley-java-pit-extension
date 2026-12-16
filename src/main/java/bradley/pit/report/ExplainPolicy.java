/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.history.Json;
import bradley.pit.history.MutantResult;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * The effective policy with origins (contract P3.2): the explain switches resolved
 * params &gt; config &gt; default, every P8.2 report key with its config-or-default origin, and
 * the per-mutant provenance records. The console block answers "what policy is in effect and
 * where did each rule come from"; the trace document adds one record per mutant — why it exists
 * and which rule, with which origin, decided its handling.
 */
public final class ExplainPolicy {

    private static final String PRECEDENCE =
            "params > config > default; config > annotation > default";

    private static final String DEFAULT_ORIGIN = "default";
    private static final String CONFIG_ORIGIN = "config";
    private static final String PARAMETER_ORIGIN = "parameter";
    private static final String ANNOTATION_ORIGIN = "annotation";

    private static final String JSON_NULL = "null";

    private final boolean consoleLogging;
    private final @Nullable Path tracePath;
    private final boolean traceDisabled;
    private final List<Rule> rules;

    private ExplainPolicy(
            boolean consoleLogging, @Nullable Path tracePath, boolean traceDisabled,
            List<Rule> rules) {
        this.consoleLogging = consoleLogging;
        this.tracePath = tracePath;
        this.traceDisabled = traceDisabled;
        this.rules = List.copyOf(rules);
    }

    /**
     * Resolves the explain switches and the policy rules: a feature parameter wins over a config
     * key, a config key over the shipped default. An invalid parameter value fails loudly,
     * naming the parameter.
     *
     * @param consoleParam the {@code explainConsole} feature parameter, or {@code null}
     * @param pathParam the {@code explainPath} feature parameter, or {@code null}
     * @param disabledParam the {@code explainDisabled} feature parameter, or {@code null}
     * @param config the parsed TOML configuration
     * @param reportDir the run's report directory, or {@code null}
     * @return the effective explain policy with origins
     */
    public static ExplainPolicy resolve(
            @Nullable String consoleParam, @Nullable String pathParam,
            @Nullable String disabledParam, ReportConfig config, @Nullable String reportDir) {
        boolean console = config.explainConsole();
        String consoleOriginKind = DEFAULT_ORIGIN;
        String consoleOriginName = "";
        if (null != consoleParam) {
            console = boolParam("explainConsole", consoleParam);
            consoleOriginKind = PARAMETER_ORIGIN;
            consoleOriginName = "explainConsole";
        } else if (config.explicitKeys().contains("report.explain.console")) {
            consoleOriginKind = CONFIG_ORIGIN;
            consoleOriginName = "report.explain.console";
        }

        @Nullable Path path = config.explainPath();
        String pathOriginKind = DEFAULT_ORIGIN;
        String pathOriginName = "";
        if (null != pathParam) {
            path = pathParam("explainPath", pathParam);
            pathOriginKind = PARAMETER_ORIGIN;
            pathOriginName = "explainPath";
        } else if (config.explicitKeys().contains("report.explain.path")) {
            pathOriginKind = CONFIG_ORIGIN;
            pathOriginName = "report.explain.path";
        }

        boolean disabled = config.explainDisabled();
        String disabledOriginKind = DEFAULT_ORIGIN;
        String disabledOriginName = "";
        if (null != disabledParam) {
            disabled = boolParam("explainDisabled", disabledParam);
            disabledOriginKind = PARAMETER_ORIGIN;
            disabledOriginName = "explainDisabled";
        } else if (config.explicitKeys().contains("report.explain.disabled")) {
            disabledOriginKind = CONFIG_ORIGIN;
            disabledOriginName = "report.explain.disabled";
        }

        String[] totalsOrigin = configOrigin(config, "report.sections.totals");
        String[] survivableOrigin = configOrigin(config, "report.sections.survivable");
        String[] historyBarsOrigin = configOrigin(config, "report.sections.history_bars");
        String[] outputPathOrigin = configOrigin(config, "report.output.path");
        String[] outputSarifOrigin = configOrigin(config, "report.output.sarif");

        List<Rule> rules = List.of(
                boolRule("explain.console", console, consoleOriginKind, consoleOriginName),
                pathRule("explain.path", path, pathOriginKind, pathOriginName),
                boolRule("explain.disabled", disabled, disabledOriginKind, disabledOriginName),
                boolRule("report.sections.totals", config.totals(),
                        totalsOrigin[0], totalsOrigin[1]),
                boolRule("report.sections.survivable", config.survivable(),
                        survivableOrigin[0], survivableOrigin[1]),
                boolRule("report.sections.history_bars", config.historyBars(),
                        historyBarsOrigin[0], historyBarsOrigin[1]),
                pathRule("report.output.path", config.outputDir(reportDir),
                        outputPathOrigin[0], outputPathOrigin[1]),
                boolRule("report.output.sarif", config.sarif(),
                        outputSarifOrigin[0], outputSarifOrigin[1]));

        return new ExplainPolicy(console, path, disabled, rules);
    }

    /**
     * Whether the console carries the policy block (on by default).
     *
     * @return whether the console block is enabled
     */
    public boolean consoleLogging() {
        return consoleLogging;
    }

    /**
     * The resolved trace file path, or {@code null} when no path is configured.
     *
     * @return the trace path, or {@code null}
     */
    public @Nullable Path tracePath() {
        return tracePath;
    }

    /**
     * Whether the disable key resolved true.
     *
     * @return whether trace writing is disabled
     */
    public boolean traceDisabled() {
        return traceDisabled;
    }

    /**
     * Whether the trace file will be written: a path is set and the disable key did not win.
     *
     * @return whether a trace file is written
     */
    public boolean writesTrace() {
        return null != tracePath && !traceDisabled;
    }

    /**
     * The console block: the effective policy with origins, and where the trace went.
     *
     * @return the console output text
     */
    public String console() {
        StringBuilder sb = new StringBuilder();
        sb.append("bradley explain — effective policy\n")
                .append("  precedence: ").append(PRECEDENCE).append('\n');
        for (Rule rule : rules) {
            sb.append("  ").append(rule.key).append(" = ").append(rule.consoleValue)
                    .append(" (").append(DEFAULT_ORIGIN.equals(rule.originKind)
                            ? rule.originKind
                            : rule.originKind + " " + rule.originName)
                    .append(")\n");
        }
        sb.append("bradley explain — trace: ");
        if (null == tracePath) {
            sb.append("not configured\n");
        } else {
            sb.append(tracePath).append(traceDisabled ? " (disabled)" : " (written)").append('\n');
        }
        return sb.toString();
    }

    /**
     * The trace document: the policy record, then one provenance record per finding, in findings
     * order. Each mutant record carries the key triple, location, status, description, killing
     * test (from {@code results}, {@code null} when none), the R2 remediation ({@code action} and
     * {@code reason} over the full finding set) and the rules that decided its handling, each
     * with its origin.
     *
     * @param findings the run's findings
     * @param results the run's raw results, keyed by mutant key
     * @return the JSON-lines trace document
     */
    public String trace(List<MutationFinding> findings, Map<MutantKey, MutantResult> results) {
        return trace(findings, results, List.of(), DEFAULT_ORIGIN, "");
    }

    /**
     * The trace document with the P3.5 exclusion records: after the mutant records, one record per
     * excluded mutant, in discovery order, carrying the reason (the matched pattern) and the
     * origin of the pattern list — {@code parameter excludeGlobs} or {@code config
     * exclusions.globs}. An empty exclusion list adds nothing: the document is byte-identical to
     * the two-argument form.
     *
     * @param findings the run's findings
     * @param results the run's raw results, keyed by mutant key
     * @param exclusions the excluded mutants, in discovery order
     * @param exclusionOriginKind where the pattern list came from ({@code parameter}/{@code config})
     * @param exclusionOriginName the parameter or config key name
     * @return the JSON-lines trace document
     */
    public String trace(
            List<MutationFinding> findings, Map<MutantKey, MutantResult> results,
            List<ExclusionRecord> exclusions, String exclusionOriginKind,
            String exclusionOriginName) {
        StringBuilder sb = new StringBuilder();
        sb.append(policyRecord()).append('\n');
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(findings);
        for (MutationFinding finding : findings) {
            sb.append(mutantRecord(finding, results, duplicates)).append('\n');
        }
        for (ExclusionRecord exclusion : exclusions) {
            sb.append(exclusionRecord(exclusion, exclusionOriginKind, exclusionOriginName))
                    .append('\n');
        }
        return sb.toString();
    }

    private String exclusionRecord(
            ExclusionRecord exclusion, String originKind, String originName) {
        return "{\"kind\":\"exclusion\",\"class\":" + Json.quote(exclusion.getClassName())
                + ",\"method\":" + Json.quote(exclusion.getMethodName())
                + ",\"operator\":" + Json.quote(exclusion.getOperatorId())
                + ",\"status\":" + Json.quote(exclusion.getStatus().name())
                + ",\"pattern\":" + Json.quote(exclusion.getPattern())
                + ",\"originKind\":" + Json.quote(originKind)
                + ",\"originName\":" + Json.quote(originName) + "}";
    }

    private String policyRecord() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"kind\":\"policy\",\"precedence\":").append(Json.quote(PRECEDENCE))
                .append(",\"rules\":[");
        boolean first = true;
        for (Rule rule : rules) {
            sb.append(first ? "" : ",")
                    .append("{\"key\":").append(Json.quote(rule.key))
                    .append(",\"value\":").append(rule.jsonValue)
                    .append(",\"originKind\":").append(Json.quote(rule.originKind))
                    .append(",\"originName\":").append(Json.quote(rule.originName))
                    .append('}');
            first = false;
        }
        sb.append("]}");
        return sb.toString();
    }

    private String mutantRecord(
            MutationFinding finding, Map<MutantKey, MutantResult> results,
            Set<String> duplicateDeltaSignatures) {
        MutantKey key = finding.getKey();
        MutantResult result = results.get(key);
        @Nullable String killingTest = null == result ? null : result.killingTest();
        SurvivableAcknowledgement ack = finding.getAcknowledgement();
        boolean stakeAnnotated = !Stake.normal().equals(finding.getStake());

        StringBuilder sb = new StringBuilder();
        sb.append("{\"kind\":\"mutant\",\"h\":").append(Json.quote(key.getMethodContentHash()))
                .append(",\"op\":").append(Json.quote(key.getOperatorId()))
                .append(",\"d\":").append(Json.quote(key.getDeltaSignature()))
                .append(",\"file\":").append(Json.quote(finding.getFile()))
                .append(",\"line\":").append(finding.getLine())
                .append(",\"status\":").append(Json.quote(finding.getStatus().name()))
                .append(",\"desc\":").append(Json.quote(finding.getDescription()))
                .append(",\"killingTest\":")
                .append(null == killingTest ? JSON_NULL : Json.quote(killingTest));
        appendAccessPath(sb, finding, duplicateDeltaSignatures);
        Remediation remediation = Taxonomy.remediation(finding, duplicateDeltaSignatures);
        sb.append(",\"remediation\":{\"action\":")
                .append(Json.quote(remediation.getAction()))
                .append(",\"reason\":").append(Json.quote(remediation.getReason()))
                .append('}');
        sb.append(",\"decidedBy\":[")
                .append("{\"rule\":\"stake\",\"originKind\":\"")
                .append(stakeAnnotated ? ANNOTATION_ORIGIN : DEFAULT_ORIGIN)
                .append("\",\"originName\":\"").append(stakeAnnotated ? "@Stake" : "")
                .append("\",\"level\":").append(Json.quote(finding.getStake().getLevel().name()))
                .append('}');
        if (null != ack) {
            sb.append(",{\"rule\":\"acknowledgement\",\"originKind\":\"")
                    .append(ANNOTATION_ORIGIN)
                    .append("\",\"originName\":\"@Survivable\",\"element\":")
                    .append(Json.quote(ack.getElement()))
                    .append(",\"text\":").append(Json.quote(ack.getText()))
                    .append('}');
        }
        if (!finding.getDomains().isEmpty()) {
            sb.append(",{\"rule\":\"domain\",\"originKind\":\"")
                    .append(ANNOTATION_ORIGIN)
                    .append("\",\"originName\":\"@Domain\",\"domains\":[");
            boolean first = true;
            for (String domain : new TreeSet<>(finding.getDomains())) {
                sb.append(first ? "" : ",").append(Json.quote(domain));
                first = false;
            }
            sb.append("]}");
        }
        sb.append("]}");
        return sb.toString();
    }

    /**
     * The P8.6 access-path provenance on a mutant record: the finding's type role and why it was
     * inferred, the matrix's policy and reason, the relocation target and the state's read fact,
     * then the derived taxonomy classification ({@code null} for a non-survivor). Absent when the
     * finding carries no access-path facts — the pre-P8.6 record is byte-identical.
     */
    private static void appendAccessPath(
            StringBuilder sb, MutationFinding finding, Set<String> duplicateDeltaSignatures) {
        AccessPathDecision decision = finding.getAccessPath();
        if (null == decision) {
            return;
        }
        String relocationTarget = decision.getRelocationTarget();
        Taxonomy taxonomy = Taxonomy.classify(finding, duplicateDeltaSignatures);
        sb.append(",\"accessPath\":{\"typeRole\":")
                .append(Json.quote(decision.getTypeRole().label()))
                .append(",\"typeRoleReason\":").append(Json.quote(decision.getTypeRoleReason()))
                .append(",\"operatorRole\":").append(Json.quote(decision.getOperatorRole().label()))
                .append(",\"policy\":").append(Json.quote(decision.getPolicy().name()))
                .append(",\"reason\":").append(Json.quote(decision.getReason()))
                .append(",\"relocationTarget\":")
                .append(null == relocationTarget ? JSON_NULL : Json.quote(relocationTarget))
                .append(",\"stateRead\":").append(decision.isStateRead())
                .append("},\"classification\":")
                .append(null == taxonomy ? JSON_NULL : Json.quote(taxonomy.name()));
    }

    private static Rule boolRule(String key, boolean value, String originKind, String originName) {
        String json = String.valueOf(value);
        return new Rule(key, json, json, originKind, originName);
    }

    private static Rule pathRule(String key, @Nullable Path path, String originKind,
            String originName) {
        String json = null == path ? JSON_NULL : Json.quote(path.toString());
        String console = null == path ? "<unset>" : path.toString();
        return new Rule(key, json, console, originKind, originName);
    }

    /** The origin pair ({@code config <key>} or {@code default}) for a config-surface key. */
    private static String[] configOrigin(ReportConfig config, String key) {
        return config.explicitKeys().contains(key)
                ? new String[] {CONFIG_ORIGIN, key}
                : new String[] {DEFAULT_ORIGIN, ""};
    }

    private static boolean boolParam(String name, String value) {
        if ("true".equals(value)) {
            return true;
        }
        if ("false".equals(value)) {
            return false;
        }
        throw new IllegalArgumentException(
                "bradley parameter '" + name + "' expects true or false, got: " + value);
    }

    private static Path pathParam(String name, String value) {
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "bradley parameter '" + name + "' must not be blank");
        }
        try {
            return Path.of(value);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(
                    "bradley parameter '" + name + "': unusable path: " + value, e);
        }
    }

    /** One effective policy rule: the resolved value and the origin that decided it. */
    private static final class Rule {
        private final String key;
        private final String jsonValue;
        private final String consoleValue;
        private final String originKind;
        private final String originName;

        private Rule(
                String key, String jsonValue, String consoleValue,
                String originKind, String originName) {
            this.key = Objects.requireNonNull(key);
            this.jsonValue = Objects.requireNonNull(jsonValue);
            this.consoleValue = Objects.requireNonNull(consoleValue);
            this.originKind = Objects.requireNonNull(originKind);
            this.originName = Objects.requireNonNull(originName);
        }
    }
}
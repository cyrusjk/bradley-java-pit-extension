/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Acceptance tests for contract P3.2 (the explain surface): the switch resolution chain, the
 * effective policy with origins, and the per-mutant provenance records.
 */
class ExplainPolicyTest {

    @TempDir Path tempDir;

    private Path config(String name, String... lines) {
        Path file = tempDir.resolve(name);
        try {
            Files.write(file, List.of(lines));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return file;
    }

    @Test
    void defaultPolicyResolvesEverySwitchToShippedDefault() {
        // spec: P3.2#O1, P3.2#I1 — no params, no config: console on, trace off, every origin default.
        ExplainPolicy policy =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");

        assertTrue(policy.consoleLogging());
        assertNull(policy.tracePath());
        assertFalse(policy.traceDisabled());
        assertFalse(policy.writesTrace());

        // The exact block: the contract pins every line — one per rule, in order, each with its
        // origin — so an append fragment removed from the console chain breaks the block, and the
        // rule order is pinned against a swapped rule list.
        assertEquals("bradley explain — effective policy\n"
                + "  precedence: params > config > default; config > annotation > default\n"
                + "  explain.console = true (default)\n"
                + "  explain.path = <unset> (default)\n"
                + "  explain.disabled = false (default)\n"
                + "  report.sections.totals = true (default)\n"
                + "  report.sections.survivable = true (default)\n"
                + "  report.sections.history_bars = true (default)\n"
                + "  report.output.path = report-dir (default)\n"
                + "  report.output.sarif = true (default)\n"
                + "bradley explain — trace: not configured\n", policy.console());
    }

    @Test
    void defaultPolicyBlockAndTraceAreDeterministic() {
        // spec: P3.2#I1 — two identical default resolves print a byte-identical block; the trace
        // over the same findings is byte-identical too.
        List<MutationFinding> findings = List.of(acknowledgedFinding());
        Map<MutantKey, MutantResult> results = Map.of(
                acknowledgedFinding().getKey(), MutantResult.of(MutantStatus.SURVIVED, null));

        ExplainPolicy first =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");
        ExplainPolicy second =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");

        assertEquals(first.console(), second.console());
        assertEquals(first.trace(findings, results), second.trace(findings, results));
    }

    @Test
    void configTracePathIsTheConfigOrigin() {
        // spec: P3.2#O2 — a config-named path writes the trace there and names the config key.
        Path file = config("explain.toml",
                "[report.explain]",
                "path = \"traces/run1\"");
        ReportConfig config = ReportConfig.load(file);

        ExplainPolicy policy = ExplainPolicy.resolve(null, null, null, config, "report-dir");

        assertEquals(Path.of("traces/run1"), policy.tracePath());
        assertTrue(policy.writesTrace());
        String trace = policy.trace(List.of(), Map.of());
        assertTrue(trace.contains("\"key\":\"explain.path\",\"value\":\"traces/run1\","
                + "\"originKind\":\"config\",\"originName\":\"report.explain.path\""), trace);
        assertTrue(policy.console().contains(
                "  explain.path = traces/run1 (config report.explain.path)\n"));
    }

    @Test
    void parameterBeatsConfigPath() {
        // spec: P3.2#O3 — params > config: the parameter path wins and the origin names it.
        Path file = config("paths.toml",
                "[report.explain]",
                "path = \"from-config\"");
        ReportConfig config = ReportConfig.load(file);

        ExplainPolicy fromConfig =
                ExplainPolicy.resolve(null, null, null, config, "report-dir");
        assertEquals(Path.of("from-config"), fromConfig.tracePath());

        ExplainPolicy fromParam = ExplainPolicy.resolve(
                null, "from-parameter", null, config, "report-dir");
        assertEquals(Path.of("from-parameter"), fromParam.tracePath());
        assertTrue(fromParam.trace(List.of(), Map.of()).contains(
                "\"key\":\"explain.path\",\"value\":\"from-parameter\","
                + "\"originKind\":\"parameter\",\"originName\":\"explainPath\""));
        assertTrue(fromParam.console().contains(
                "  explain.path = from-parameter (parameter explainPath)\n"));
    }

    @Test
    void consoleOffOnEitherChannelKeepsTheTrace() {
        // spec: P3.2#O4 — console off suppresses the block, never the trace write.
        Path file = config("console-off.toml",
                "[report.explain]",
                "path = \"t\"",
                "console = false");
        ReportConfig config = ReportConfig.load(file);

        ExplainPolicy viaParam =
                ExplainPolicy.resolve("false", "t2", null, ReportConfig.defaults(), "report-dir");
        assertFalse(viaParam.consoleLogging());
        assertTrue(viaParam.writesTrace());

        ExplainPolicy viaConfig = ExplainPolicy.resolve(null, null, null, config, "report-dir");
        assertFalse(viaConfig.consoleLogging());
        assertTrue(viaConfig.writesTrace());
    }

    @Test
    void disableSkipsWritingAndKeepsThePathRule() {
        // spec: P3.2#O5, P3.2#I3 — the disabled trace is never written; the path rule survives.
        ExplainPolicy disabled = ExplainPolicy.resolve(
                null, "t", "true", ReportConfig.defaults(), "report-dir");
        assertEquals(Path.of("t"), disabled.tracePath());
        assertTrue(disabled.traceDisabled());
        assertFalse(disabled.writesTrace());
        assertTrue(disabled.trace(List.of(), Map.of()).contains(
                "\"key\":\"explain.path\",\"value\":\"t\",\"originKind\":\"parameter\","
                + "\"originName\":\"explainPath\""));
        assertTrue(disabled.console().contains("bradley explain — trace: t (disabled)\n"));

        // Disable without a path: nothing to disable, no failure.
        ExplainPolicy noPath = ExplainPolicy.resolve(null, null, "true",
                ReportConfig.defaults(), "report-dir");
        assertFalse(noPath.writesTrace());
        assertTrue(noPath.console().endsWith("bradley explain — trace: not configured\n"));
    }

    @Test
    void invalidParameterValuesFailNamingTheParameter() {
        // spec: P3.2#O7, P3.2#I4 — a non-boolean or blank parameter fails, naming it.
        IllegalArgumentException console = assertThrows(IllegalArgumentException.class,
                () -> ExplainPolicy.resolve("maybe", null, null,
                        ReportConfig.defaults(), "report-dir"));
        assertTrue(console.getMessage().contains("explainConsole"), console.getMessage());

        IllegalArgumentException disabled = assertThrows(IllegalArgumentException.class,
                () -> ExplainPolicy.resolve(null, null, "1",
                        ReportConfig.defaults(), "report-dir"));
        assertTrue(disabled.getMessage().contains("explainDisabled"), disabled.getMessage());

        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> ExplainPolicy.resolve(null, "   ", null,
                        ReportConfig.defaults(), "report-dir"));
        assertTrue(blank.getMessage().contains("explainPath"), blank.getMessage());
    }

    @Test
    void traceCarriesOneRecordPerMutantInFindingsOrder() {
        // spec: P3.2#O6, P3.2#I2 — one record per finding, in findings order, with the deciding
        // rules and their origins.
        MutationFinding killed = MutationFinding.of(
                MutantKey.of("h1", "bradley.INCREMENTS", "d1"), "src/Fixture.java", 5,
                MutantStatus.KILLED, "replaced 0 with 1");
        MutationFinding survivor = MutationFinding.of(
                MutantKey.of("h2", "bradley.SCREENING_ZERO", "d2"), "src/Fixture.java", 10,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal());
        MutationFinding acknowledged = acknowledgedFinding();
        List<MutationFinding> findings = List.of(killed, survivor, acknowledged);
        Map<MutantKey, MutantResult> results = Map.of(
                killed.getKey(), MutantResult.of(MutantStatus.KILLED, "FixtureTest#exactValueIsExact"),
                survivor.getKey(), MutantResult.of(MutantStatus.SURVIVED, null),
                acknowledged.getKey(), MutantResult.of(MutantStatus.SURVIVED, null));

        List<String> lines =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                        .trace(findings, results).lines().collect(java.util.stream.Collectors.toList());

        assertEquals(4, lines.size(), "one policy record plus one record per finding");
        // The exact records: the contract pins each record's full shape — key triple, location,
        // status, description, killing test and the deciding rules with their origins — so an
        // append fragment removed from the record chain breaks its record, and the record tail is
        // pinned against a removed closing append.
        assertEquals("{\"kind\":\"mutant\",\"h\":\"h1\",\"op\":\"bradley.INCREMENTS\",\"d\":\"d1\","
                + "\"file\":\"src/Fixture.java\",\"line\":5,\"status\":\"KILLED\","
                + "\"desc\":\"replaced 0 with 1\","
                + "\"killingTest\":\"FixtureTest#exactValueIsExact\","
                + "\"remediation\":{\"action\":\"write a test\","
                + "\"reason\":\"no taxonomy classification for status KILLED:"
                + " default to the safe action\"},"
                + "\"decidedBy\":[{\"rule\":\"stake\",\"originKind\":\"default\",\"originName\":\"\","
                + "\"level\":\"NORMAL\"}]}", lines.get(1),
                "the killed record names its killing test");
        assertEquals("{\"kind\":\"mutant\",\"h\":\"h2\",\"op\":\"bradley.SCREENING_ZERO\",\"d\":\"d2\","
                + "\"file\":\"src/Fixture.java\",\"line\":10,\"status\":\"SURVIVED\","
                + "\"desc\":\"replaced 0 with 1\",\"killingTest\":null,"
                + "\"remediation\":{\"action\":\"write a test\",\"reason\":\"taxonomy SURVIVED\"},"
                + "\"decidedBy\":[{\"rule\":\"stake\",\"originKind\":\"default\",\"originName\":\"\","
                + "\"level\":\"NORMAL\"}]}", lines.get(2), "findings order is kept");
        assertEquals("{\"kind\":\"mutant\",\"h\":\"h3\",\"op\":\"bradley.SCREENING_ZERO\",\"d\":\"d3\","
                + "\"file\":\"src/Fixture.java\",\"line\":30,\"status\":\"SURVIVED\","
                + "\"desc\":\"replaced 0 with 1\",\"killingTest\":null,"
                + "\"remediation\":{\"action\":\"write a test\",\"reason\":\"taxonomy SURVIVED\"},"
                + "\"decidedBy\":["
                + "{\"rule\":\"stake\",\"originKind\":\"default\",\"originName\":\"\",\"level\":\"NORMAL\"},"
                + "{\"rule\":\"acknowledgement\",\"originKind\":\"annotation\",\"originName\":\"@Survivable\","
                + "\"element\":\"FixtureTest#acknowledgedValueIsTouched\",\"text\":\"the summary figure stays\"},"
                + "{\"rule\":\"domain\",\"originKind\":\"annotation\",\"originName\":\"@Domain\","
                + "\"domains\":[\"payments\"]}]}", lines.get(3));
    }

    @Test
    void domainRuleNamesTheAnnotationAndItsLabels() {
        // spec: P3.2#O8 — a conferring @Domain produces an annotation-origin domain rule; an
        // ungrouped mutant carries none.
        MutationFinding grouped = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Fixture.java", 1,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(),
                Set.of("payments", "critical"));
        MutationFinding ungrouped = MutationFinding.of(
                MutantKey.of("h2", "bradley.SCREENING_ZERO", "d2"), "src/Fixture.java", 2,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal());
        Map<MutantKey, MutantResult> results = Map.of(
                grouped.getKey(), MutantResult.of(MutantStatus.SURVIVED, null),
                ungrouped.getKey(), MutantResult.of(MutantStatus.SURVIVED, null));

        List<String> lines =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                        .trace(List.of(grouped, ungrouped), results)
                        .lines().collect(java.util.stream.Collectors.toList());

        assertTrue(lines.get(1).contains(
                "{\"rule\":\"domain\",\"originKind\":\"annotation\",\"originName\":\"@Domain\","
                + "\"domains\":[\"critical\",\"payments\"]}"), lines.get(1));
        assertFalse(lines.get(2).contains("\"rule\":\"domain\""),
                "an ungrouped mutant carries no domain rule");
    }

    @Test
    void policyRecordLeadsTheTraceWithBothChains() {
        // spec: P3.2#O9 — the first record is the policy record: both precedence chains and a
        // key, value and origin pair per rule.
        String trace =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                        .trace(List.of(), Map.of());
        String policy = trace.lines().findFirst().orElse("");

        // The exact record: the contract pins the full shape — both precedence chains, then one
        // rule per switch with its key, value and origin pair, in the console block's order — so
        // an append fragment removed from the policy chain breaks the record.
        assertEquals("{\"kind\":\"policy\",\"precedence\":\"params > config > default; "
                + "config > annotation > default\",\"rules\":["
                + "{\"key\":\"explain.console\",\"value\":true,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"explain.path\",\"value\":null,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"explain.disabled\",\"value\":false,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"report.sections.totals\",\"value\":true,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"report.sections.survivable\",\"value\":true,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"report.sections.history_bars\",\"value\":true,\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"report.output.path\",\"value\":\"report-dir\",\"originKind\":\"default\",\"originName\":\"\"},"
                + "{\"key\":\"report.output.sarif\",\"value\":true,\"originKind\":\"default\",\"originName\":\"\"}"
                + "]}", policy);
    }

    @Test
    void criticalStakeRendersAsAnAnnotationOrigin() {
        // spec: P3.2#O6 — a stake that differs from the shipped default is an annotation origin.
        MutationFinding critical = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Fixture.java", 1,
                MutantStatus.SURVIVED, "replaced 0 with 1",
                Stake.of(StakeLevel.CRITICAL, Set.of(), ""));
        Map<MutantKey, MutantResult> results = Map.of(
                critical.getKey(), MutantResult.of(MutantStatus.SURVIVED, null));

        String trace = ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                .trace(List.of(critical), results);

        assertTrue(trace.contains(
                "{\"rule\":\"stake\",\"originKind\":\"annotation\",\"originName\":\"@Stake\","
                + "\"level\":\"CRITICAL\"}"), trace);
    }

    private MutationFinding acknowledgedFinding() {
        return MutationFinding.of(
                MutantKey.of("h3", "bradley.SCREENING_ZERO", "d3"), "src/Fixture.java", 30,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(), Set.of("payments"),
                new SurvivableAcknowledgement("FixtureTest#acknowledgedValueIsTouched",
                        "the summary figure stays", Set.of("payments")));
    }
}
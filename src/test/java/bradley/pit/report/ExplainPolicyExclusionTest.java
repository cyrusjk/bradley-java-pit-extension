/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Unit acceptance tests for the explain trace's exclusion records (contract P3.5), derived from
 * {@code docs/history/contracts/P3.5.md}. The P3.2 console block and policy record do not grow: the
 * exclusion records are the explain surface, self-describing with the origin of the pattern list.
 */
class ExplainPolicyExclusionTest {

    private static final String OP = "bradley.FIELD_WRITES";

    private static MutationFinding finding(int line) {
        return MutationFinding.of(
                MutantKey.of("hash-" + line, OP, "sig-" + line),
                "src/main/java/Foo.java", line, MutantStatus.KILLED, "desc",
                Stake.normal(), Set.of(), null);
    }

    private static ExclusionRecord excluded(
            String pattern, String className, String methodName, MutantStatus status) {
        return ExclusionRecord.of(pattern, className, methodName, OP, status);
    }

    @Test
    void theTraceCarriesOneSelfDescribingExclusionRecordPerExcludedMutant() {
        // spec: P3.5#O10 — after the mutant records, one record per excluded mutant in discovery
        // order, kind "exclusion", naming the reason (the pattern) and the origin of the pattern
        // list — the channel that configured it.
        ExplainPolicy policy =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");
        List<MutationFinding> findings = List.of(finding(42), finding(43));
        Map<MutantKey, MutantResult> results = Map.of(
                findings.get(0).getKey(), MutantResult.of(MutantStatus.KILLED, "T"));

        String trace = policy.trace(findings, results,
                List.of(
                        excluded("com.example.*", "com.example.Foo", "run", MutantStatus.KILLED),
                        excluded("com.example.*", "com.example.Bar", "go", MutantStatus.SURVIVED)),
                "parameter", "excludeGlobs");

        List<String> lines = List.of(trace.split("\n"));
        assertEquals(5, lines.size(), "the policy record, two mutant records, two exclusions");
        assertTrue(lines.get(0).startsWith("{\"kind\":\"policy\""),
                "the policy record stays first");
        assertTrue(lines.get(1).startsWith("{\"kind\":\"mutant\""));
        assertTrue(lines.get(2).startsWith("{\"kind\":\"mutant\""));
        assertEquals("{\"kind\":\"exclusion\",\"class\":\"com.example.Foo\",\"method\":\"run\","
                        + "\"operator\":\"bradley.FIELD_WRITES\",\"status\":\"KILLED\","
                        + "\"pattern\":\"com.example.*\",\"originKind\":\"parameter\","
                        + "\"originName\":\"excludeGlobs\"}",
                lines.get(3), "the first exclusion record, pinned exactly");
        assertTrue(lines.get(4).contains("\"class\":\"com.example.Bar\""),
                "the second exclusion record follows in discovery order");
        assertTrue(lines.get(4).contains("\"status\":\"SURVIVED\""));
    }

    @Test
    void theConfigChannelOriginNamesTheConfigKey() {
        // spec: P3.5#O9, P3.5#O10 — the origin distinguishes the channel: a config-configured
        // pattern list records originKind "config" with the key name, not the parameter name.
        ExplainPolicy policy =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");

        String trace = policy.trace(List.of(), Map.of(),
                List.of(excluded("com.example.*", "com.example.Foo", "run",
                        MutantStatus.KILLED)),
                "config", "exclusions.globs");

        assertTrue(trace.contains("\"originKind\":\"config\""), trace);
        assertTrue(trace.contains("\"originName\":\"exclusions.globs\""), trace);
    }

    @Test
    void anEmptyExclusionListAddsNothingAndTheTwoArgumentFormIsUnchanged() {
        // spec: P3.5#O11, P3.5#I1 — with no exclusions the five-argument trace is byte-identical
        // to the two-argument trace: the P3.2 surface does not grow.
        ExplainPolicy policy =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");
        List<MutationFinding> findings = List.of(finding(42));
        Map<MutantKey, MutantResult> results = Map.of(
                findings.get(0).getKey(), MutantResult.of(MutantStatus.KILLED, "T"));

        assertEquals(policy.trace(findings, results),
                policy.trace(findings, results, List.of(), "parameter", "excludeGlobs"));
        assertFalse(policy.trace(findings, results).contains("\"kind\":\"exclusion\""));
    }

    @Test
    void theConsoleBlockAndPolicyRecordDoNotGrowWithTheExclusionSurface() {
        // spec: P3.5 Surface — the pinned P3.2 block is untouched: the same eight rule lines, the
        // same policy record — the exclusion records live only in the trace document.
        ExplainPolicy policy =
                ExplainPolicy.resolve(null, null, null, ReportConfig.defaults(), "report-dir");

        String trace = policy.trace(List.of(), Map.of(),
                List.of(excluded("com.example.*", "com.example.Foo", "run",
                        MutantStatus.KILLED)),
                "parameter", "excludeGlobs");

        assertTrue(trace.startsWith("{\"kind\":\"policy\",\"precedence\":"), trace);
        assertFalse(trace.substring(0, trace.indexOf('\n')).contains("excludeGlobs"),
                "the policy record's rule list does not name the exclusion parameter");
        assertEquals(2, trace.split("\n").length, "the policy record plus one exclusion record");
    }
}
/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.DeltaLog;
import bradley.pit.history.IntroducedMutant;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunDelta;
import bradley.pit.history.RunHeader;
import bradley.pit.history.Transition;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Acceptance tests for contract R5 (the three-tab report): the ordered tab structure, the
 * coverage tree's collapsed navigability, the Deltas tab's windowed counts and linked
 * regressions, the Trends tab's configured threshold lines, and input-order independence.
 */
class ReportWriterTabsTest {

    private static final String OP = "bradley.NEGATE_CONDITIONALS";

    private static MutantKey key(String deltaSignature) {
        return MutantKey.of("hash-" + deltaSignature, OP, deltaSignature);
    }

    private static MutationFinding finding(
            MutantStatus status, String description, int line, String deltaSignature) {
        return MutationFinding.of(
                key(deltaSignature), "src/main/java/Payments.java", line, status,
                description, Stake.normal(), Set.of(), null);
    }

    private static ClassCoverage coverage(
            String className, List<String> source, List<Integer> codeLines, Set<Integer> covered) {
        return ClassCoverage.of(className, source, codeLines, covered);
    }

    private static TabData tabData(
            List<ClassCoverage> coverage, Map<String, List<MutationFinding>> byClass,
            String seriesPath, RunDelta delta) {
        return TabData.of(coverage, byClass, seriesPath, delta);
    }

    private static Map<String, List<MutationFinding>> byClass(
            String className, MutationFinding... findings) {
        Map<String, List<MutationFinding>> map = new TreeMap<>();
        map.put(className, new ArrayList<>(List.of(findings)));
        return map;
    }

    private static List<ClassCoverage> twoClassCoverage() {
        return List.of(
                coverage("com.example.cart.Cart",
                        List.of("public class Cart {", "  int count;", "}", ""),
                        List.of(1, 2), Set.of(1)),
                coverage("com.example.pricing.Tax", null, List.of(10, 11, 12), Set.of(10, 11)));
    }

    @Test
    void theDocumentHeadCarriesTheTitleAndStyles() {
        // spec: R5 — every report carries the doctype, title, style block and heading.
        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")));
        assertTrue(html.contains("<!doctype html>\n<html lang=\"en\">\n<head>\n"
                + "<meta charset=\"utf-8\">\n<title>Bradley report</title>\n<style>\n"));
        assertTrue(html.contains("body { font-family: -apple-system, 'Segoe UI', Roboto, sans-serif;"
                + " color: #1f2328; margin: 24px 32px; line-height: 1.45; }\n"));
        assertTrue(html.contains("</style>\n</head>\n<body>\n<h1>Bradley report</h1>\n"));
    }

    @Test
    void theThreeTabsRenderInOrder() {
        // spec: R5/D1 — Coverage, Deltas, Trends, ordered, no single primary lens.
        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")),
                null, ReportConfig.defaults(), List.of(), List.of(),
                tabData(twoClassCoverage(), byClass("com.example.cart.Cart",
                        finding(MutantStatus.SURVIVED, "negated conditional", 1, "s")),
                        null, null));

        int coverage = html.indexOf("id=\"tab-coverage\"");
        int deltas = html.indexOf("id=\"tab-deltas\"");
        int trends = html.indexOf("id=\"tab-trends\"");
        assertTrue(coverage >= 0 && deltas > coverage && trends > deltas,
                "the tabs must render in the order Coverage, Deltas, Trends");
        assertTrue(html.contains("id=\"panel-coverage\""));
        assertTrue(html.contains("id=\"panel-deltas\""));
        assertTrue(html.contains("id=\"panel-trends\""));
    }

    @Test
    void absentTabDataRendersThePreR5Document() {
        // spec: R5 — the tabs are the grown structure; without tab data the document is
        // unchanged, so every pre-R5 consumer keeps its byte-identical report.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "negated conditional", 42, "k"));
        String without = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of(), List.of());
        String withNull = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of(), List.of(), null);
        assertEquals(without, withNull);
        assertFalse(without.contains("class=\"tabs\""));
    }

    @Test
    void theCoverageTreeIsCollapsedAndNavigable() {
        // spec: R5 — package and class levels expandable, never the whole coverage on one page;
        // every line marked covered, uncovered or non-code; mutant lines annotated.
        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")),
                null, ReportConfig.defaults(), List.of(), List.of(),
                tabData(twoClassCoverage(),
                        byClass("com.example.cart.Cart",
                                finding(MutantStatus.SURVIVED, "negated conditional", 2, "s")),
                        null, null));

        assertTrue(html.contains("<details class=\"pkg\" data-package=\"com.example.cart\""));
        assertTrue(html.contains("<details class=\"pkg\" data-package=\"com.example.pricing\""));
        assertTrue(html.contains("<details class=\"cls\" data-class=\"com.example.cart.Cart\""));
        assertFalse(html.contains("<details class=\"pkg\" data-package=\"com.example.cart\" open"),
                "the package level must start collapsed");
        assertFalse(html.contains("<details class=\"cls\" data-class=\"com.example.cart.Cart\" open"),
                "the class level must start collapsed");
        // Cart line 1 covered, line 2 uncovered and carrying the survivor's annotation.
        assertTrue(html.contains("<tr class=\"cov-yes\" data-line=\"1\""));
        assertTrue(html.contains("<tr class=\"cov-no\" data-line=\"2\""));
        int line2 = html.indexOf("<tr class=\"cov-no\" data-line=\"2\"");
        String row = html.substring(line2, html.indexOf("</tr>", line2));
        assertTrue(row.contains("negated conditional"), "the mutant's line carries its annotation");
        assertTrue(row.contains("SURVIVED"));
        // Tax has no source located: line numbers only, never a guess.
        assertTrue(html.contains("Source not located"));
        assertTrue(html.contains("int count;"), "the located source line renders");
    }

    @Test
    void theDeltasTabWithoutALogRendersItsAbsentState() {
        // spec: R5 — no log, no comparable delta: the absent state, never a failure.
        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")),
                null, ReportConfig.defaults(), List.of(), List.of(),
                tabData(twoClassCoverage(), Map.of(), null, null));
        assertTrue(html.contains("data-window=\"none\""));
        assertTrue(html.contains("No delta log wired"));
    }

    @Test
    void theDeltasTabCountsTheWindowAndLinksTheRegression(@TempDir Path tempDir) {
        // spec: R5 — per-run fixed/added/removed counts track the window; the current run's
        // newly-failed mutants are linked with the DESIGN §6.2 diagnosis.
        Path log = tempDir.resolve("history.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(IntroducedMutant.of(ref("d1"), MutantResult.of(MutantStatus.KILLED, null))));
        RunDelta current = RunDelta.delta(
                List.of(Transition.of(
                        MutantStatus.KILLED, MutantStatus.SURVIVED, ref("d1"), null,
                        StakeLevel.NORMAL, false)),
                List.of(), List.of());

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.SURVIVED, "negated conditional", 42, "d1")),
                log, ReportConfig.defaults(), List.of(), List.of(),
                tabData(twoClassCoverage(), byClass("com.example.cart.Cart"), null, current));

        assertTrue(html.contains("<tr data-run=\"1\" data-verdict-changes=\"0\""
                + " data-fixed=\"0\" data-added=\"1\" data-removed=\"0\""),
                "the log run's counts come from the log's own records");
        assertTrue(html.contains("<tr data-run=\"current\" data-verdict-changes=\"1\""
                + " data-fixed=\"0\" data-added=\"0\" data-removed=\"0\""),
                "the current run's counts come from its computed delta");
        assertTrue(html.contains("data-transition=\"KILLED&gt;SURVIVED\""
                + " data-diagnosis=\"test erosion\""),
                "the regression is linked with its §6.2 diagnosis");
        assertTrue(html.contains("src/main/java/Payments.java:42"),
                "the regression links the current finding's location");
    }

    @Test
    void theTrendsTabDrawsTheConfiguredThresholds() {
        // spec: R5 — the Trends tab draws the threshold lines it is configured with.
        ReportConfig config = ReportConfig.parse(
                "[trends]\nscore_target = \"90\"\ncoverage_target = \"80\"");

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")),
                null, config, List.of(), List.of(),
                tabData(twoClassCoverage(), Map.of(), null, null));

        assertTrue(html.contains("data-threshold=\"trends.score_target\" data-value=\"90.0\""));
        assertTrue(html.contains("data-threshold=\"trends.coverage_target\" data-value=\"80.0\""));
        assertTrue(html.contains("data-chart=\"score\""));
        assertTrue(html.contains("data-chart=\"coverage\""));
        assertTrue(html.contains("data-chart=\"verdict-changes\""));
        assertTrue(html.contains("data-chart=\"domain-survivors\""));
        assertTrue(html.contains("data-chart=\"operator-kill-rate\""));
    }

    @Test
    void theTrendsTabWithoutThresholdsDrawsNoThresholdLines() {
        // spec: R5 — absent thresholds draw no threshold lines.
        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "negated conditional", 42, "k")),
                null, ReportConfig.defaults(), List.of(), List.of(),
                tabData(twoClassCoverage(), Map.of(), null, null));
        assertFalse(html.contains("data-threshold="));
    }

    @Test
    void renderingIsIndependentOfInputOrder() {
        // spec: R5 — the same as ReportWriterTest's determinism: shuffled findings and a
        // shuffled coverage list must not drift the document.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "negated conditional", 42, "k"),
                finding(MutantStatus.SURVIVED, "replaced return", 43, "s"),
                finding(MutantStatus.KILLED, "removed call", 44, "r"));
        List<ClassCoverage> coverage = twoClassCoverage();
        Map<String, List<MutationFinding>> byClass = byClass("com.example.cart.Cart",
                finding(MutantStatus.SURVIVED, "negated conditional", 2, "s"));

        String first = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of(), List.of(), tabData(coverage, byClass, null, null));

        List<MutationFinding> reversed = new ArrayList<>(findings);
        java.util.Collections.reverse(reversed);
        List<ClassCoverage> reversedCoverage = new ArrayList<>(coverage);
        java.util.Collections.reverse(reversedCoverage);
        Map<String, List<MutationFinding>> sameByClass = byClass("com.example.cart.Cart",
                finding(MutantStatus.SURVIVED, "negated conditional", 2, "s"));

        String second = ReportWriter.write(reversed, null, ReportConfig.defaults(),
                List.of(), List.of(), tabData(reversedCoverage, sameByClass, null, null));

        assertEquals(first, second);
    }

    private static RunHeader header(String runId, String configHash) {
        return RunHeader.of(runId, "c-" + runId, null, configHash, 1, "pitest", 0,
                "2026-12-15T00:00:00Z");
    }

    private static MutantRef ref(String deltaSignature) {
        return MutantRef.of(
                key(deltaSignature),
                MutantAddress.of("com.example.cart.Cart", "run", "()V", 42, OP, 0));
    }
}
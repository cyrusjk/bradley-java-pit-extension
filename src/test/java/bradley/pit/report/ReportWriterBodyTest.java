/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Implementation-pinned document shape for the P8.1 report writer: the exact body of a small
 * report (totals, per-element and per-domain groups, escaped author text), so an edit that drops
 * a section, a group or an escape is caught. The contract-level obligations are the blind
 * {@link ReportWriterTest}; this test is the implementer's own guard on the markup.
 */
class ReportWriterBodyTest {

    private static MutationFinding finding(
            MutantStatus status, String description, int line, SurvivableAcknowledgement ack) {
        String op = "bradley.SCREENING_ZERO";
        return MutationFinding.of(
                MutantKey.of("h-" + line, op, "d-" + line),
                "Payments.java",
                line,
                status,
                description,
                Stake.normal(),
                Set.of(),
                ack);
    }

    private static String item(String status, String desc, int line, String text) {
        return "<li class=\"ack\" data-status=\"" + status + "\">"
                + "<span class=\"status status-" + status + "\">" + status + "</span> "
                + "<span class=\"desc\">" + desc + "</span> "
                + "<span class=\"loc\">Payments.java:" + line + " bradley.SCREENING_ZERO</span>"
                + (text.isEmpty() ? "" : " <span class=\"text\">" + text + "</span>")
                + "</li>\n";
    }

    @Test
    void reportBodyRendersTotalsElementGroupsDomainGroupsAndEscapes() {
        // spec: P8.1#O1, P8.1#O3, P8.1#O4, P8.1#O6 — exact body for one counted kill, one counted
        // survivor, and two acknowledged results (one method-level with two domains and text, one
        // class-level with markup characters in its text).
        SurvivableAcknowledgement rounding = new SurvivableAcknowledgement(
                "PaymentsTest#rounding", "keeps the ledger consistent", Set.of("payments", "critical"));
        SurvivableAcknowledgement plain = new SurvivableAcknowledgement(
                "AlphaTest", "note & <b>", Set.of("payments"));
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "replaced return", 7, null),
                finding(MutantStatus.SURVIVED, "removed call", 9, null),
                finding(MutantStatus.SURVIVED, "negated conditional", 42, rounding),
                finding(MutantStatus.KILLED, "killed & <escaped> \"quote\" 'single'", 50, plain));

        String html = ReportWriter.write(findings);

        String expectedBody = "<h1>Bradley report</h1>\n"
                + "<section id=\"totals\" data-killed=\"1\" data-survived=\"1\""
                + " data-acknowledged=\"2\" data-score=\"50.0\">\n"
                + "<h2>Totals</h2>\n"
                + "<p><b>Bradley score: 50.0%</b> — 1 killed · 1 survived · 2 acknowledged"
                + " (excluded from both counts)</p>\n"
                + "</section>\n"
                + "<section id=\"survivable\">\n"
                + "<h2>Survivable</h2>\n"
                + "<h3>By test element</h3>\n"
                + "<section class=\"element\" data-element=\"AlphaTest\">\n"
                + "<h4>AlphaTest</h4>\n<ul>\n"
                + item("KILLED", "killed &amp; &lt;escaped&gt; &quot;quote&quot; &#39;single&#39;",
                        50, "note &amp; &lt;b&gt;")
                + "</ul>\n</section>\n"
                + "<section class=\"element\" data-element=\"PaymentsTest#rounding\">\n"
                + "<h4>PaymentsTest#rounding</h4>\n<ul>\n"
                + item("SURVIVED", "negated conditional", 42, "keeps the ledger consistent")
                + "</ul>\n</section>\n"
                + "<h3>By domain</h3>\n"
                + "<section class=\"domain\" data-domain=\"critical\">\n"
                + "<h4>critical</h4>\n<ul>\n"
                + item("SURVIVED", "negated conditional", 42, "keeps the ledger consistent")
                + "</ul>\n</section>\n"
                + "<section class=\"domain\" data-domain=\"payments\">\n"
                + "<h4>payments</h4>\n<ul>\n"
                + item("SURVIVED", "negated conditional", 42, "keeps the ledger consistent")
                + item("KILLED", "killed &amp; &lt;escaped&gt; &quot;quote&quot; &#39;single&#39;",
                        50, "note &amp; &lt;b&gt;")
                + "</ul>\n</section>\n"
                + "</section>\n</body>\n</html>\n";

        assertEquals(expectedBody, html.substring(html.indexOf("<h1>")),
                "the report body is the full deterministic document");
        assertEquals(expectedBody, bodyOf(ReportWriter.write(List.of(
                        findings.get(3), findings.get(1), findings.get(0), findings.get(2)))),
                "input order does not change the document (P8.1#I1)");
    }

    @Test
    void emptySurvivableSectionSaysSoAndOmitsGroups() {
        // spec: P8.1#I3 — no acknowledged results means no element/domain groups are invented.
        String html = ReportWriter.write(List.of(finding(MutantStatus.KILLED, "killed", 7, null)));

        String expectedBody = "<h1>Bradley report</h1>\n"
                + "<section id=\"totals\" data-killed=\"1\" data-survived=\"0\""
                + " data-acknowledged=\"0\" data-score=\"100.0\">\n"
                + "<h2>Totals</h2>\n"
                + "<p><b>Bradley score: 100.0%</b> — 1 killed · 0 survived · 0 acknowledged"
                + " (excluded from both counts)</p>\n"
                + "</section>\n"
                + "<section id=\"survivable\">\n"
                + "<h2>Survivable</h2>\n"
                + "<p class=\"muted\">No acknowledged results in this run.</p>\n"
                + "</section>\n</body>\n</html>\n";

        assertEquals(expectedBody, bodyOf(html));
    }

    @Test
    void theDocumentHeadPrecedesTheBody() {
        // spec: P8.1#O1, P8.6#O10 — the document opens with the doctype, the title and the style
        // block before the h1; a dropped head append is caught (the exact-body guard starts at h1).
        String html = ReportWriter.write(List.of(finding(MutantStatus.KILLED, "killed", 7, null)));

        assertEquals("<!doctype html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n"
                + "<title>Bradley report</title>\n<style>\n", html.substring(0, html.indexOf("body {")));
        assertEquals("</style>\n</head>\n<body>\n", html.substring(
                html.indexOf("</style>\n"), html.indexOf("<h1>Bradley report</h1>")));
    }

    @Test
    void ignorableResultsLeaveBothTotalsCounts() {
        // spec: P8.1#O1 — an IGNORABLE finding is excluded from both counts like an acknowledged one.
        MutationFinding ignorable = MutationFinding.of(
                MutantKey.of("h-3", "bradley.SCREENING_ZERO", "d-3"),
                "Payments.java", 3, MutantStatus.SURVIVED, "ignorable survivor",
                Stake.of(bradley.annotations.StakeLevel.IGNORABLE, Set.of(), ""),
                Set.of());
        String html = ReportWriter.write(List.of(
                finding(MutantStatus.KILLED, "killed", 7, null), ignorable));

        assertEquals("100.0", dataScore(html));
    }

    private static String bodyOf(String html) {
        return html.substring(html.indexOf("<h1>"));
    }

    private static String dataScore(String html) {
        int at = html.indexOf("data-score=\"");
        int start = at + "data-score=\"".length();
        return html.substring(start, html.indexOf('"', start));
    }
}

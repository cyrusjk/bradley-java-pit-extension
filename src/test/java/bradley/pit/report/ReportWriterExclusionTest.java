/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Unit acceptance tests for the report's exclusions section (contract P3.5), derived from
 * {@code docs/history/contracts/P3.5.md}. The section's condition is the configured pattern list: with
 * patterns, every pattern's count is visible (zero included); without, the document is the
 * pre-P3.5 report, byte-identical.
 */
class ReportWriterExclusionTest {

    private static final String OP = "bradley.FIELD_WRITES";

    private static MutationFinding finding(MutantStatus status, int line) {
        return MutationFinding.of(
                MutantKey.of("hash-" + line, OP, "sig-" + line),
                "src/main/java/Foo.java", line, status, "desc", Stake.normal(), Set.of(), null);
    }

    private static ExclusionRecord excluded(
            String pattern, String className, String methodName, MutantStatus status) {
        return ExclusionRecord.of(pattern, className, methodName, OP, status);
    }

    @Test
    void theSectionCarriesEveryPatternCountAndOneRowPerExcludedMutant() {
        // spec: P3.5#O5, P3.5#I5 — the count equals the number of mutants the pattern matched,
        // and each matched mutant has a row naming the status, the Class#method address and the
        // operator: over-matching is reported in full, never capped or deduped.
        String html = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("com.example.*"),
                List.of(
                        excluded("com.example.*", "com.example.Foo", "run", MutantStatus.KILLED),
                        excluded("com.example.*", "com.example.Bar", "go", MutantStatus.SURVIVED)));

        assertTrue(html.contains("<section id=\"exclusions\" data-excluded=\"2\">"), html);
        assertTrue(html.contains("<li data-pattern=\"com.example.*\" data-count=\"2\">"),
                "the pattern row counts both matches");
        assertTrue(html.contains("<li data-status=\"KILLED\">"), "the killed row");
        assertTrue(html.contains("com.example.Foo#run"), "the address of the first row");
        assertTrue(html.contains("<li data-status=\"SURVIVED\">"), "the survived row");
        assertTrue(html.contains("com.example.Bar#go"), "the address of the second row");
        assertTrue(html.contains(OP), "the operator of the rows");
    }

    @Test
    void aZeroMatchPatternIsListedMarkedMatchedNothingAndTheRunIsNotTheMechanism() {
        // spec: P3.5#O6, P3.5#I5 — a configured pattern that matched nothing still gets its row,
        // marked `matched nothing`: the stale-glob signal, visible rather than silent — and the
        // section renders even with zero exclusions (the visibility is the guarantee).
        String html = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("nomatch.*"), List.of());

        assertTrue(html.contains("<section id=\"exclusions\" data-excluded=\"0\">"), html);
        assertTrue(html.contains("<li data-pattern=\"nomatch.*\" data-count=\"0\">"), html);
        assertTrue(html.contains("matched nothing"), html);
        assertFalse(html.contains("Excluded mutants"),
                "no mutant rows when nothing was excluded");
    }

    @Test
    void thePatternRowsRenderInConfiguredOrder() {
        // spec: P3.5#O4, P3.5#I3 — the by-pattern list follows the configured order, not the
        // records' or any set iteration.
        String html = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("zzz.*", "aaa.*"),
                List.of(excluded("aaa.*", "com.example.Aaa", "run", MutantStatus.KILLED)));

        int zzz = html.indexOf("data-pattern=\"zzz.*\"");
        int aaa = html.indexOf("data-pattern=\"aaa.*\"");
        assertTrue(zzz >= 0 && aaa >= 0 && zzz < aaa,
                "the configured order (zzz then aaa) survives into the report");
    }

    @Test
    void theMutantRowsAreSortedSoDiscoveryOrderCannotDriftOutput() {
        // spec: P3.5#I3 — the rows render sorted by the record's rendered fields: the same
        // records in a different input order produce the same section.
        ExclusionRecord first = excluded("com.example.*", "com.example.Foo", "run",
                MutantStatus.KILLED);
        ExclusionRecord second = excluded("com.example.*", "com.example.Bar", "go",
                MutantStatus.SURVIVED);
        String ordered = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("com.example.*"), List.of(first, second));
        String shuffled = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("com.example.*"), List.of(second, first));

        assertEquals(ordered, shuffled);
        assertTrue(ordered.indexOf("com.example.Bar#go") < ordered.indexOf("com.example.Foo#run"),
                "the sorted order is deterministic, not discovery order");
    }

    @Test
    void theExclusionsSectionRendersItsExactMarkup() {
        // spec: P3.5 Surface, P3.5#O5, P3.5#O6 — the section's exact text: singular/plural nouns,
        // the zero-match marker, configured pattern order, sorted mutant rows and every wrapper.
        String html = ReportWriter.write(List.of(), null, ReportConfig.defaults(),
                List.of("one.*", "multi.*", "none.*"),
                List.of(
                        excluded("multi.*", "com.example.B", "go", MutantStatus.SURVIVED),
                        excluded("one.*", "com.example.One", "run", MutantStatus.KILLED),
                        excluded("multi.*", "com.example.A", "run", MutantStatus.KILLED)));

        int start = html.indexOf("<section id=\"exclusions\"");
        int end = html.indexOf("<section id=\"survivable\"");
        String expected = "<section id=\"exclusions\" data-excluded=\"3\">\n"
                + "<h2>Exclusions</h2>\n"
                + "<p class=\"muted\">3 mutants excluded by glob pattern — out of Bradley's"
                + " derived totals.</p>\n"
                + "<h3>By pattern</h3>\n<ul>\n"
                + "<li data-pattern=\"one.*\" data-count=\"1\">one.* — 1 mutant excluded</li>\n"
                + "<li data-pattern=\"multi.*\" data-count=\"2\">multi.* — 2 mutants excluded</li>\n"
                + "<li data-pattern=\"none.*\" data-count=\"0\">none.* — matched nothing</li>\n"
                + "</ul>\n"
                + "<h3>Excluded mutants</h3>\n"
                + "<section class=\"pattern\" data-pattern=\"one.*\">\n<h4>one.*</h4>\n<ul>\n"
                + "<li data-status=\"KILLED\"><span class=\"status status-KILLED\">KILLED</span>"
                + " <span class=\"desc\">com.example.One#run</span>"
                + " <span class=\"loc\">bradley.FIELD_WRITES</span></li>\n"
                + "</ul>\n</section>\n"
                + "<section class=\"pattern\" data-pattern=\"multi.*\">\n<h4>multi.*</h4>\n<ul>\n"
                + "<li data-status=\"KILLED\"><span class=\"status status-KILLED\">KILLED</span>"
                + " <span class=\"desc\">com.example.A#run</span>"
                + " <span class=\"loc\">bradley.FIELD_WRITES</span></li>\n"
                + "<li data-status=\"SURVIVED\"><span class=\"status status-SURVIVED\">SURVIVED"
                + "</span> <span class=\"desc\">com.example.B#go</span>"
                + " <span class=\"loc\">bradley.FIELD_WRITES</span></li>\n"
                + "</ul>\n</section>\n"
                + "</section>\n";
        assertTrue(start >= 0 && end > start, html);
        assertEquals(expected, html.substring(start, end));
    }

    @Test
    void noPatternsConfiguredRendersNoSectionAndIsByteIdenticalToTheThreeArgumentForm() {
        // spec: P3.5#O11, P3.5#I1 — absence is today's behaviour: no exclusions section, and the
        // five-argument write with empty pattern/record lists equals the pre-P3.5 document.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, 42), finding(MutantStatus.SURVIVED, 43));

        String threeArg = ReportWriter.write(findings, null, ReportConfig.defaults());
        String fiveArgEmpty = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of(), List.of());
        String fiveArgRecords = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of(), List.of(excluded("com.example.*", "com.example.Foo", "run",
                        MutantStatus.KILLED)));

        assertEquals(threeArg, fiveArgEmpty, "the empty lists render the pre-P3.5 document");
        assertFalse(fiveArgEmpty.contains("<section id=\"exclusions\""));
        // A record without a configured pattern has no pattern row to render under — the section
        // is still absent: the section's condition is the configured patterns.
        assertFalse(fiveArgRecords.contains("<section id=\"exclusions\""));
    }

    @Test
    void excludedMutantsAreNotCountedInBradleysDerivedTotals() {
        // spec: P3.5#O8, P3.5#I2 — the totals count the findings: an excluded mutant is not in
        // the findings stream, so it inflates neither the killed nor the survived count, and the
        // score is computed over the findings alone.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, 42), finding(MutantStatus.SURVIVED, 43));
        String html = ReportWriter.write(findings, null, ReportConfig.defaults(),
                List.of("com.example.*"),
                List.of(
                        excluded("com.example.*", "com.example.Foo", "run", MutantStatus.SURVIVED),
                        excluded("com.example.*", "com.example.Foo", "run", MutantStatus.SURVIVED),
                        excluded("com.example.*", "com.example.Foo", "run", MutantStatus.SURVIVED)));

        assertTrue(html.contains("<section id=\"totals\" data-killed=\"1\" data-survived=\"1\""),
                "the totals count the findings, not the exclusions");
        assertTrue(html.contains("data-excluded=\"3\""), "the exclusions count the records");
    }
}
/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Acceptance tests for the P8.5 additions to {@code ReportConfig}: filenames and overlay. */
class ReportConfigProfileTest {

    @Test
    void filenameKeysDefaultToTheShippedNames() {
        // spec: P8.5#O11 — absent filename keys keep the shipped artifact names.
        ReportConfig config = ReportConfig.defaults();
        assertEquals("bradley-report.html", config.reportFile());
        assertEquals("baseline.jsonl", config.baselineFile());
        assertEquals("findings.jsonl", config.findingsFile());
        assertEquals("bradley.sarif", config.sarifFile());
    }

    @Test
    void filenameKeysParseAndOverride() {
        // spec: P8.5#O11 — the filename keys parse and are carried by the config.
        ReportConfig config = ReportConfig.parse(
                "report.output.report_file = \"ci.html\"\n"
                + "report.output.baseline_file = \"ci-baseline.jsonl\"\n"
                + "report.output.findings_file = \"ci-findings.jsonl\"\n"
                + "report.output.sarif_file = \"ci.sarif\"\n");
        assertEquals("ci.html", config.reportFile());
        assertEquals("ci-baseline.jsonl", config.baselineFile());
        assertEquals("ci-findings.jsonl", config.findingsFile());
        assertEquals("ci.sarif", config.sarifFile());
    }

    @Test
    void rejectsAFilenameCarryingADirectoryOrDot() {
        // spec: P8.5#O11 — a filename is a bare file name, not a path.
        for (String bad : new String[] {"\"out/ci.html\"", "\"..\"", "\".\"", "\"\"", "\"../x.html\""}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> ReportConfig.parse("report.output.report_file = " + bad + "\n"));
            assertTrue(e.getMessage().contains("report_file"), e.getMessage());
        }
    }

    @Test
    void overlayTakesOnlyTheOverridesExplicitKeys() {
        // spec: P8.5#O5 — overlay: explicit keys in the override win, the rest stay put.
        ReportConfig base = ReportConfig.parse(
                "[report.sections]\ntotals = false\n"
                + "[report.output]\npath = \"out/base\"\nsarif = true\n");
        ReportConfig overrides = ReportConfig.parse(
                "report.output.sarif = false\n"
                + "report.output.report_file = \"ci.html\"\n");
        ReportConfig merged = base.overlay(overrides);
        assertFalse(merged.totals());
        assertTrue(merged.survivable());
        assertEquals(Path.of("out/base"), merged.outputDir("report-dir"));
        assertFalse(merged.sarif());
        assertEquals("ci.html", merged.reportFile());
        assertEquals("baseline.jsonl", merged.baselineFile());
        assertEquals(Set.of("report.sections.totals", "report.output.path",
                "report.output.sarif", "report.output.report_file"),
                merged.explicitKeys());
    }
}

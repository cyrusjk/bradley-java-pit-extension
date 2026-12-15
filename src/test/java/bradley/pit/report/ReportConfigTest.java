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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceptance tests for contract P8.2 (the TOML config surface and its parser). */
class ReportConfigTest {

    @TempDir Path tempDir;

    private Path config(String name, String... lines) {
        Path file = tempDir.resolve(name);
        try {
            Files.write(file, java.util.List.of(lines));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return file;
    }

    @Test
    void defaultsCarryEveryTaskKey() {
        // spec: P8.2#O6 — absent config = all switches on, output under reportDir, sarif written.
        ReportConfig config = ReportConfig.defaults();
        assertTrue(config.totals());
        assertTrue(config.survivable());
        assertTrue(config.historyBars());
        assertTrue(config.sarif());
        assertEquals(Path.of("build/reports/pitest"), config.outputDir("build/reports/pitest"));
    }

    @Test
    void loadsEverySchemaKey() {
        // spec: P8.2#O4 — output.path and output.sarif are read alongside the section switches.
        Path file = config("full.toml",
                "# a run config",
                "[report.sections]",
                "totals = false",
                "survivable = false",
                "history_bars = false",
                "[report.output]",
                "path = \"out/custom-report\"",
                "sarif = false");
        ReportConfig config = ReportConfig.load(file);
        assertFalse(config.totals());
        assertFalse(config.survivable());
        assertFalse(config.historyBars());
        assertFalse(config.sarif());
        assertEquals(Path.of("out/custom-report"), config.outputDir("build/reports/pitest"));
    }

    @Test
    void dottedKeysAreAccepted() {
        // spec: P8.2#O1 — standard TOML dotted keys address the same switches as tables.
        Path file = config("dotted.toml",
                "report.sections.totals = false  # keep survivable on",
                "report.output.sarif = true");
        ReportConfig config = ReportConfig.load(file);
        assertFalse(config.totals());
        assertTrue(config.survivable());
        assertTrue(config.sarif());
    }

    @Test
    void partialConfigMergesWithDefaults() {
        // spec: P8.2#O7 — a one-key file leaves every other switch at its default.
        Path file = config("partial.toml",
                "[report.sections]",
                "totals = false");
        ReportConfig config = ReportConfig.load(file);
        assertFalse(config.totals());
        assertTrue(config.survivable());
        assertTrue(config.historyBars());
        assertTrue(config.sarif());
        assertEquals(Path.of("report-dir"), config.outputDir("report-dir"));
    }

    @Test
    void malformedLineFailsLoudly() {
        // spec: P8.2#O5 — a line that is not `key = value` refuses the run.
        Path file = config("malformed.toml", "this is not toml");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("line 1"), error.getMessage());
    }

    @Test
    void unknownKeyFailsLoudly() {
        // spec: P8.2#O5 — a typo'd key is rejected rather than silently ignored.
        Path file = config("unknown.toml",
                "[report.sections]",
                "totalls = false");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("totalls"), error.getMessage());
    }

    @Test
    void wrongTypeFailsLoudly() {
        // spec: P8.2#O5 — a bool key given a string is a type error, not a coerced value.
        Path file = config("wrong-type.toml",
                "[report.sections]",
                "totals = \"yes\"");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("totals"), error.getMessage());
    }

    @Test
    void negativeIntegerFailsLoudly() {
        // spec: P8.2#O5 — the grammar accepts only non-negative integers; -1 is refused.
        Path file = config("negative.toml",
                "[report.sections]",
                "totals = -1");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("negative"), error.getMessage());
    }

    @Test
    void blankOutputPathFailsLoudly() {
        // spec: P8.2#O5 — an unusable path is refused, not treated as the default.
        Path file = config("blank-path.toml",
                "[report.output]",
                "path = \"   \"");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("report.output.path"), error.getMessage());
    }

    @Test
    void missingConfigFileFailsLoudly() {
        // spec: P8.2#O8 — a missing configPath file refuses the run, naming the path.
        Path missing = tempDir.resolve("absent.toml");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(missing));
        assertTrue(error.getMessage().contains("absent.toml"), error.getMessage());
    }

    @Test
    void whitespaceAroundLinesTablesAndKeysIsIgnored() {
        // spec: P8.2#O7 — ordinary TOML whitespace around a table header, key and value parses.
        Path file = config("spaces.toml",
                "  [ report.sections ]  ",
                "  totals  =  false  ");
        ReportConfig config = ReportConfig.load(file);
        assertFalse(config.totals());
        assertTrue(config.survivable());
    }

    @Test
    void escapedStringValueIsDecoded() {
        // spec: P8.2#O4 — a quoted path decodes the TOML backslash escapes.
        Path file = config("escaped.toml",
                "[report.output]",
                "path = \"out\\\\slash\\\"quote\\ttab\\nline\"");
        ReportConfig config = ReportConfig.load(file);
        assertEquals(Path.of("out\\slash\"quote\ttab\nline"), config.outputDir(null));
    }

    @Test
    void unsupportedEscapeFailsLoudly() {
        // spec: P8.2#O5 — an unknown escape sequence in a quoted string is a grammar error.
        Path file = config("bad-escape.toml",
                "[report.output]",
                "path = \"bad\\q\"");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(file));
        assertTrue(error.getMessage().contains("unsupported escape"), error.getMessage());
    }

    @Test
    void explainKeysParseFromTableAndDottedForm() {
        // spec: P3.2#O2 — the report.explain keys parse in both spellings and are tracked as
        // explicit, so an origin can tell a config key from a shipped default.
        Path table = config("explain-table.toml",
                "[report.explain]",
                "console = false",
                "path = \"traces/run1\"",
                "disabled = true");
        ReportConfig fromTable = ReportConfig.load(table);
        assertFalse(fromTable.explainConsole());
        assertEquals(Path.of("traces/run1"), fromTable.explainPath());
        assertTrue(fromTable.explainDisabled());
        assertEquals(Set.of("report.explain.console", "report.explain.path",
                "report.explain.disabled"), fromTable.explicitKeys());

        Path dotted = config("explain-dotted.toml", "report.explain.console = false");
        ReportConfig fromDotted = ReportConfig.load(dotted);
        assertFalse(fromDotted.explainConsole());
        assertEquals(Set.of("report.explain.console"), fromDotted.explicitKeys());
    }

    @Test
    void explainKeysAbsentAreTheShippedDefaults() {
        // spec: P3.2#I1 — absent explain keys keep the shipped defaults: console on, trace off,
        // disable off, and a one-key file names exactly that key.
        ReportConfig defaults = ReportConfig.defaults();
        assertTrue(defaults.explainConsole());
        assertNull(defaults.explainPath());
        assertFalse(defaults.explainDisabled());
        assertTrue(defaults.explicitKeys().isEmpty());

        Path file = config("one-key.toml",
                "[report.sections]",
                "totals = false");
        ReportConfig config = ReportConfig.load(file);
        assertTrue(config.explainConsole());
        assertNull(config.explainPath());
        assertFalse(config.explainDisabled());
        assertEquals(Set.of("report.sections.totals"), config.explicitKeys());
    }

    @Test
    void explainKeyGrammarFailsLoudly() {
        // spec: P3.2#O7 — the explain keys ride the P8.2 grammar: a wrong type, a blank path, an
        // unknown key or a duplicate fails loudly, naming the key.
        Path wrongType = config("explain-wrong-type.toml",
                "[report.explain]",
                "console = \"yes\"");
        IllegalArgumentException typeError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(wrongType));
        assertTrue(typeError.getMessage().contains("report.explain.console"),
                typeError.getMessage());

        Path blankPath = config("explain-blank-path.toml",
                "[report.explain]",
                "path = \"   \"");
        IllegalArgumentException blankError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(blankPath));
        assertTrue(blankError.getMessage().contains("report.explain.path"), blankError.getMessage());

        Path unknown = config("explain-unknown.toml",
                "[report.explain]",
                "verbosely = true");
        IllegalArgumentException unknownError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(unknown));
        assertTrue(unknownError.getMessage().contains("report.explain.verbosely"),
                unknownError.getMessage());

        Path duplicate = config("explain-duplicate.toml",
                "[report.explain]",
                "console = true",
                "console = false");
        IllegalArgumentException duplicateError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(duplicate));
        assertTrue(duplicateError.getMessage().contains("duplicate"), duplicateError.getMessage());
    }

    @Test
    void stateKeysParseFromTableAndDottedForm() {
        // spec: P3.3#O1 — the state and gating keys parse in both spellings and are tracked as
        // explicit, so an origin can tell a config key from a shipped default.
        Path fromTable = config("state-table.toml",
                "[history]",
                "path = \"state/history.jsonl\"",
                "[metrics]",
                "path = \"state/metrics.jsonl\"",
                "retention = \"10\"",
                "[coverage]",
                "path = \"state/coverage.jsonl\"",
                "retention = \"5\"",
                "[domain]",
                "fail_threshold = \"payments=2\"");
        ReportConfig table = ReportConfig.load(fromTable);
        assertEquals("state/history.jsonl", table.historyPath());
        assertEquals("state/metrics.jsonl", table.metricsPath());
        assertEquals("10", table.metricsRetention());
        assertEquals("state/coverage.jsonl", table.coveragePath());
        assertEquals("5", table.coverageRetention());
        assertEquals("payments=2", table.domainFailThreshold());
        assertEquals(Set.of("history.path", "metrics.path", "metrics.retention",
                "coverage.path", "coverage.retention",
                "domain.fail_threshold"), table.explicitKeys());

        Path fromDotted = config("state-dotted.toml",
                "history.path = \"h.jsonl\"",
                "metrics.retention = \"3\"",
                "domain.fail_threshold = \"critical=1\"");
        ReportConfig dotted = ReportConfig.load(fromDotted);
        assertEquals("h.jsonl", dotted.historyPath());
        assertEquals("3", dotted.metricsRetention());
        assertEquals("critical=1", dotted.domainFailThreshold());
        assertNull(dotted.coveragePath());
        assertEquals(Set.of("history.path", "metrics.retention", "domain.fail_threshold"),
                dotted.explicitKeys());
    }

    @Test
    void stateKeysAbsentAreNullAndOneKeyFileNamesOnlyThatKey() {
        // spec: P3.3#I1, P3.3#I2 — absent state keys are null (today's behaviour), and a one-key
        // file leaves the other state keys at their defaults.
        ReportConfig defaults = ReportConfig.defaults();
        assertNull(defaults.historyPath());
        assertNull(defaults.metricsPath());
        assertNull(defaults.metricsRetention());
        assertNull(defaults.coveragePath());
        assertNull(defaults.coverageRetention());
        assertNull(defaults.domainFailThreshold());

        Path file = config("state-one-key.toml",
                "[history]",
                "path = \"only-history.jsonl\"");
        ReportConfig config = ReportConfig.load(file);
        assertEquals("only-history.jsonl", config.historyPath());
        assertNull(config.metricsPath());
        assertNull(config.metricsRetention());
        assertNull(config.coveragePath());
        assertNull(config.coverageRetention());
        assertNull(config.domainFailThreshold());
    }

    @Test
    void stateKeyGrammarFailsLoudly() {
        // spec: P3.3#O4 — a wrong type, a blank value, a duplicate or a blank threshold on the
        // state keys fails loudly, naming the key or line, before any mutation work.
        Path wrongType = config("state-wrong-type.toml",
                "[coverage]",
                "retention = true");
        IllegalArgumentException typeError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(wrongType));
        assertTrue(typeError.getMessage().contains("coverage.retention"), typeError.getMessage());

        Path blankPath = config("state-blank-path.toml",
                "[history]",
                "path = \"   \"");
        IllegalArgumentException blankError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(blankPath));
        assertTrue(blankError.getMessage().contains("history.path"), blankError.getMessage());

        Path duplicate = config("state-duplicate.toml",
                "[coverage]",
                "retention = \"1\"",
                "retention = \"2\"");
        IllegalArgumentException duplicateError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(duplicate));
        assertTrue(duplicateError.getMessage().contains("duplicate"), duplicateError.getMessage());

        Path blankThreshold = config("state-blank-threshold.toml",
                "[domain]",
                "fail_threshold = \"\"");
        IllegalArgumentException thresholdError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(blankThreshold));
        assertTrue(thresholdError.getMessage().contains("domain.fail_threshold"),
                thresholdError.getMessage());
    }

    @Test
    void unshippedStateKeyFailsAsUnknown() {
        // spec: P3.3#O7 — the config surface is closed: a key or table no shipped parameter backs
        // is unknown, so the surface cannot silently grow.
        Path unshipped = config("state-unshipped.toml",
                "[mutation]",
                "sets = \"strong\"");
        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(unshipped));
        assertTrue(error.getMessage().contains("mutation"), error.getMessage());
    }

    @Test
    void theExclusionKeyParsesFromTableAndDottedFormAndRidesExplicitKeys() {
        // spec: P3.5#O9, P3.5#I6 — the exclusions table and its key parse in both spellings and
        // are tracked as explicit, so the explain origin can tell a config key from a default.
        Path fromTable = config("exclusions-table.toml",
                "[exclusions]",
                "globs = \"com.foo.*,com.bar.*\"");
        ReportConfig table = ReportConfig.load(fromTable);
        assertEquals("com.foo.*,com.bar.*", table.exclusionGlobs());
        assertEquals(Set.of("exclusions.globs"), table.explicitKeys());

        Path fromDotted = config("exclusions-dotted.toml",
                "exclusions.globs = \"**.generated.*\"");
        ReportConfig dotted = ReportConfig.load(fromDotted);
        assertEquals("**.generated.*", dotted.exclusionGlobs());
        assertEquals(Set.of("exclusions.globs"), dotted.explicitKeys());
    }

    @Test
    void theExclusionKeyIsAbsentByDefault() {
        // spec: P3.5#I1 — absent is today's behaviour: no patterns, null, not named explicit.
        ReportConfig defaults = ReportConfig.defaults();
        assertNull(defaults.exclusionGlobs());
        assertTrue(defaults.explicitKeys().isEmpty());
    }

    @Test
    void theExclusionKeyGrammarFailsLoudly() {
        // spec: P3.5 Surface — the P8.2 grammar applies: blank and unquoted values fail naming
        // the key or line; the pattern grammar itself is enforced where the patterns are consumed.
        Path blank = config("exclusions-blank.toml",
                "[exclusions]",
                "globs = \"\"");
        IllegalArgumentException blankError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(blank));
        assertTrue(blankError.getMessage().contains("exclusions.globs"), blankError.getMessage());

        Path unquoted = config("exclusions-unquoted.toml",
                "[exclusions]",
                "globs = com.foo.*");
        IllegalArgumentException unquotedError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(unquoted));
        assertTrue(unquotedError.getMessage().contains("exclusions.globs"),
                unquotedError.getMessage());

        Path duplicate = config("exclusions-duplicate.toml",
                "[exclusions]",
                "globs = \"a.*\"",
                "globs = \"b.*\"");
        IllegalArgumentException duplicateError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(duplicate));
        assertTrue(duplicateError.getMessage().contains("duplicate"), duplicateError.getMessage());
    }

    @Test
    void trendsKeysParseAndAreTrackedAsExplicit() {
        // spec: R5 — the trends table carries the Trends thresholds: a concern-grouped table with
        // snake_case leaves, the P3.3 naming precedent; absent = no threshold line.
        Path file = config("trends.toml",
                "[trends]",
                "score_target = \"90\"",
                "coverage_target = \"80\"");
        ReportConfig config = ReportConfig.load(file);
        assertEquals("90", config.scoreTarget());
        assertEquals("80", config.coverageTarget());
        assertEquals(Set.of("trends.score_target", "trends.coverage_target"),
                config.explicitKeys());

        assertNull(ReportConfig.defaults().scoreTarget());
        assertNull(ReportConfig.defaults().coverageTarget());
    }

    @Test
    void trendsKeyGrammarFailsLoudly() {
        // spec: R5 — the trends keys ride the P8.2 grammar: unquoted and blank values fail naming
        // the key or line; the number grammar itself is enforced where the target is consumed.
        Path unquoted = config("trends-unquoted.toml",
                "[trends]",
                "score_target = 90");
        IllegalArgumentException unquotedError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(unquoted));
        assertTrue(unquotedError.getMessage().contains("trends.score_target"),
                unquotedError.getMessage());

        Path duplicate = config("trends-duplicate.toml",
                "[trends]",
                "score_target = \"90\"",
                "score_target = \"80\"");
        IllegalArgumentException duplicateError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(duplicate));
        assertTrue(duplicateError.getMessage().contains("duplicate"), duplicateError.getMessage());

        Path unknown = config("trends-unknown.toml",
                "[trends]",
                "score_targets = \"90\"");
        IllegalArgumentException unknownError =
                assertThrows(IllegalArgumentException.class, () -> ReportConfig.load(unknown));
        assertTrue(unknownError.getMessage().contains("unknown config key"),
                unknownError.getMessage());
    }
}

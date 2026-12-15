/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceptance tests for contract P8.5 (the profiles-file grammar of {@code ProfilesConfig}). */
class ProfilesConfigTest {

    @TempDir Path tempDir;

    @Test
    void parsesAProfileWithMutatorsAndReportConfig() {
        // spec: P8.5#O1, P8.5#O2 — a profile carries both its mutation list and its report config.
        ProfilesConfig config = ProfilesConfig.parse(
                "[profiles.ci]\n"
                + "mutators = \"FAST, bradley.SCREENING\"\n"
                + "report.output.path = \"build/bradley/ci\"\n"
                + "report.sections.totals = false\n"
                + "report.output.sarif = false\n");
        assertEquals(List.of("ci"), config.profileNames());
        ProfilesConfig.Profile ci = config.profile("ci");
        assertNotNull(ci);
        assertEquals(List.of("FAST", "bradley.SCREENING"), ci.mutators());
        assertEquals(Path.of("build/bradley/ci"),
                ci.config().outputDir("build/reports/pitest"));
        assertFalse(ci.config().totals());
        assertTrue(ci.config().survivable());
        assertFalse(ci.config().sarif());
    }

    @Test
    void acceptsNestedConfigSubtables() {
        // spec: P8.5#O2 — a profile's report keys may live in a nested table header.
        ProfilesConfig config = ProfilesConfig.parse(
                "[profiles.staging]\n"
                + "mutators = \"MATH\"\n"
                + "[profiles.staging.report.sections]\n"
                + "survivable = false\n");
        assertFalse(config.profile("staging").config().survivable());
        assertTrue(config.profile("staging").config().totals());
    }

    @Test
    void acceptsFilenameKeysAndDefaultsOthers() {
        // spec: P8.5#O11 — a profile can name artifact filenames; unnamed filenames keep defaults.
        ProfilesConfig config = ProfilesConfig.parse(
                "[profiles.dev]\n"
                + "mutators = \"MATH\"\n"
                + "report.output.report_file = \"dev.html\"\n"
                + "report.output.baseline_file = \"dev-baseline.jsonl\"\n");
        assertEquals("dev.html", config.profile("dev").config().reportFile());
        assertEquals("dev-baseline.jsonl", config.profile("dev").config().baselineFile());
        assertEquals("findings.jsonl", config.profile("dev").config().findingsFile());
        assertEquals("bradley.sarif", config.profile("dev").config().sarifFile());
    }

    @Test
    void profileNamesInReturnsSelectedDefinedProfilesInSelectionOrder() {
        // spec: P8.5#O3, P8.5#O8 — only defined profile names in the selection count as selected.
        ProfilesConfig config = ProfilesConfig.parse(
                "[profiles.dev]\nmutators = \"MATH\"\n"
                + "[profiles.ci]\nmutators = \"MATH\"\n");
        assertEquals(List.of("ci", "dev"), config.profileNamesIn(List.of("X", "ci", "MATH", "dev")));
        assertEquals(List.of(), config.profileNamesIn(List.of("MATH", "NOPE")));
        assertEquals(List.of(), config.profileNamesIn(null));
    }

    @Test
    void rejectsAProfileWithNoMutators() {
        // spec: P8.5#O9 — every profile carries its mutation list; a missing one is malformed.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse(
                        "[profiles.ci]\n"
                        + "report.output.sarif = false\n"));
        assertTrue(e.getMessage().contains("ci"), e.getMessage());
        assertTrue(e.getMessage().contains("mutators"), e.getMessage());
        assertTrue(e.getMessage().contains("line 1"), e.getMessage());
    }

    @Test
    void rejectsUnknownTopLevelTableAndKey() {
        // spec: P8.5#O9 — the file has one namespace: [profiles.<name>].
        IllegalArgumentException table = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse("[other]\nci = \"MATH\"\n"));
        assertTrue(table.getMessage().contains("line 1"), table.getMessage());
        IllegalArgumentException key = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse("ci = \"MATH\"\n"));
        assertTrue(key.getMessage().contains("line 1"), key.getMessage());
    }

    @Test
    void rejectsUnknownConfigKeyNamingTheProfilesLine() {
        // spec: P8.5#O9 — config keys inside a profile are validated by the P8.2/P3.3 grammar.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse(
                        "[profiles.ci]\n"
                        + "mutators = \"MATH\"\n"
                        + "report.sections.totalls = false\n"));
        assertTrue(e.getMessage().contains("line 3"), e.getMessage());
        assertTrue(e.getMessage().contains("totalls"), e.getMessage());
    }

    @Test
    void rejectsDuplicateProfileKeysAndDuplicateTables() {
        // spec: P8.5#O9 — a duplicate mutators key or duplicate table fails naming the line.
        IllegalArgumentException key = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse(
                        "[profiles.ci]\nmutators = \"MATH\"\nmutators = \"INVERT_NEGS\"\n"));
        assertTrue(key.getMessage().contains("line 3"), key.getMessage());
        IllegalArgumentException table = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse(
                        "[profiles.ci]\nmutators = \"MATH\"\n[profiles.ci]\n"));
        assertTrue(table.getMessage().contains("line 3"), table.getMessage());
    }

    @Test
    void rejectsBlankMutatorsAndEmptyMember() {
        // spec: P8.5#O9 — an empty profile list is a typo, not an empty selection.
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse("[profiles.ci]\nmutators = \"\"\n"));
        assertTrue(blank.getMessage().contains("blank"), blank.getMessage());
        IllegalArgumentException member = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse("[profiles.ci]\nmutators = \"MATH,\"\n"));
        assertTrue(member.getMessage().contains("empty member"), member.getMessage());
        assertTrue(member.getMessage().contains("ci"), member.getMessage());
    }

    @Test
    void rejectsAProfileNameThatIsNotASingleToken() {
        // spec: P8.5#O9 — the name is selectable through --mutators, so no whitespace or comma.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.parse("[profiles.ci env]\nmutators = \"MATH\"\n"));
        assertTrue(e.getMessage().contains("single token"), e.getMessage());
    }

    @Test
    void loadNamesAnUnreadableFile() {
        // spec: P8.5#O9 — a missing file fails naming the path, not a silent empty profile set.
        Path missing = tempDir.resolve("absent.toml");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ProfilesConfig.load(missing));
        assertTrue(e.getMessage().contains(missing.toString()), e.getMessage());
    }

    @Test
    void explicitKeysNameTheProfilesConfigKeys() {
        // spec: P8.5#O5 — the overlay knows exactly which keys the profile named.
        ProfilesConfig config = ProfilesConfig.parse(
                "[profiles.ci]\n"
                + "mutators = \"MATH\"\n"
                + "report.output.sarif = false\n");
        assertEquals(Set.of("report.output.sarif"),
                config.profile("ci").config().explicitKeys());
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.profile.ProfilesGroup;
import bradley.pit.report.ReportConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceptance tests for how the listener applies a selected profile over config and params. */
class ProfileApplicationTest {

    @TempDir Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty(ProfilesGroup.PROPERTY);
    }

    private Path write(String name, String... lines) {
        Path file = tempDir.resolve(name);
        try {
            Files.write(file, List.of(lines));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return file;
    }

    @Test
    void profileOverridesOnlyTheKeysItNames() {
        // spec: P8.5#O5 — the profile is an overlay: unnamed keys keep the configPath values.
        ReportConfig base = ReportConfig.load(write("base.toml",
                "[report.sections]",
                "totals = false",
                "[report.output]",
                "path = \"out/base\""));
        System.setProperty(ProfilesGroup.PROPERTY, write("profiles.toml",
                "[profiles.ci]",
                "mutators = \"MATH\"",
                "report.output.sarif = false").toString());
        ReportConfig merged = CollectorListenerFactory.applyProfile(base, List.of("ci"));
        assertFalse(merged.totals());
        assertEquals(Path.of("out/base"), merged.outputDir("report-dir"));
        assertFalse(merged.sarif());
        assertTrue(merged.survivable());
    }

    @Test
    void featureParameterWinsOverTheProfile() {
        // spec: P8.5#O6 — params > profile > configPath > default.
        System.setProperty(ProfilesGroup.PROPERTY, write("profiles.toml",
                "[profiles.ci]",
                "mutators = \"MATH\"",
                "history.path = \"profile.jsonl\"").toString());
        ReportConfig merged = CollectorListenerFactory.applyProfile(
                ReportConfig.defaults(), List.of("ci"));
        assertEquals("profile.jsonl", merged.historyPath());
        CollectorListenerFactory.RunSettings settings = CollectorListenerFactory.resolveSettings(
                "param.jsonl", null, null, null, null, null, merged);
        assertEquals("param.jsonl", settings.historyPath());
    }

    @Test
    void twoSelectedProfilesFailLoudlyNamingBoth() {
        // spec: P8.5#O7 — at most one profile per run; two fail loudly naming both.
        System.setProperty(ProfilesGroup.PROPERTY, write("profiles.toml",
                "[profiles.dev]", "mutators = \"MATH\"",
                "[profiles.ci]", "mutators = \"MATH\"").toString());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> CollectorListenerFactory.applyProfile(
                        ReportConfig.defaults(), List.of("dev", "ci")));
        assertTrue(e.getMessage().contains("dev"), e.getMessage());
        assertTrue(e.getMessage().contains("ci"), e.getMessage());
    }

    @Test
    void absentOrUnselectedPropertyLeavesTheBaseConfigUnchanged() {
        // spec: P8.5#O8 — no property, or no selected profile name, changes nothing.
        ReportConfig base = ReportConfig.load(write("base.toml",
                "[report.sections]", "totals = false"));
        assertEquals(base.totals(),
                CollectorListenerFactory.applyProfile(base, List.of("MATH")).totals());
        System.setProperty(ProfilesGroup.PROPERTY, write("profiles.toml",
                "[profiles.ci]", "mutators = \"MATH\"",
                "report.sections.totals = true").toString());
        ReportConfig plain = CollectorListenerFactory.applyProfile(base, List.of("MATH"));
        assertFalse(plain.totals());
        assertEquals(Path.of("report-dir"), plain.outputDir("report-dir"));
    }
}

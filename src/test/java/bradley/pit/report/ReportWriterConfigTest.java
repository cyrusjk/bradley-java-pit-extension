/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.DeltaLog;
import bradley.pit.history.IntroducedMutant;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunHeader;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceptance tests for contract P8.2 (report writer honours the config switches). */
class ReportWriterConfigTest {

    @TempDir Path tempDir;

    private static final String OP = "bradley.NEGATE_CONDITIONALS";

    private static MutantKey key(String deltaSignature) {
        return MutantKey.of("hash-" + deltaSignature, OP, deltaSignature);
    }

    private static MutationFinding finding(
            MutantStatus status, String description, int line, String deltaSignature,
            boolean acknowledged) {
        SurvivableAcknowledgement ack = acknowledged
                ? new SurvivableAcknowledgement("PaymentsTest", "", Set.of())
                : null;
        return MutationFinding.of(
                key(deltaSignature),
                "src/main/java/Payments.java",
                line,
                status,
                description,
                Stake.normal(),
                Set.of(),
                ack);
    }

    private static RunHeader header(String runId, String configHash) {
        return RunHeader.of(runId, "c-" + runId, null, configHash, 1, "pitest", 0,
                "2026-12-15T00:00:00Z");
    }

    private static IntroducedMutant introduced(String deltaSignature, MutantStatus status) {
        MutantRef ref = MutantRef.of(
                key(deltaSignature),
                MutantAddress.of("com.example.Payments", "run", "()V", 42, OP, 0));
        return IntroducedMutant.of(ref, MutantResult.of(status, null));
    }

    @Test
    void totalsDisabledOmitsTotalsSectionOnly() {
        // spec: P8.2#O1 — totals=false removes the totals section; survivable still renders.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "counted kill", 42, "k", false),
                finding(MutantStatus.SURVIVED, "acknowledged survivor", 43, "s", true));
        ReportConfig config = ReportConfig.parse("[report.sections]\ntotals = false");

        String html = ReportWriter.write(findings, null, config);

        assertFalse(html.contains("<section id=\"totals\""), "totals section must be absent");
        assertTrue(html.contains("<section id=\"survivable\""), "survivable section must remain");
        assertTrue(html.contains("acknowledged survivor"));
    }

    @Test
    void survivableDisabledOmitsSurvivableSectionOnly() {
        // spec: P8.2#O2 — survivable=false omits the section even when acknowledgements exist.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "counted kill", 42, "k", false),
                finding(MutantStatus.SURVIVED, "acknowledged survivor", 43, "s", true));
        ReportConfig config = ReportConfig.parse("[report.sections]\nsurvivable = false");

        String html = ReportWriter.write(findings, null, config);

        assertFalse(html.contains("<section id=\"survivable\""),
                "survivable section must be absent");
        assertFalse(html.contains("acknowledged survivor"));
        assertTrue(html.contains("<section id=\"totals\""), "totals section must remain");
    }

    @Test
    void historyBarsDisabledOmitsBarCells() {
        // spec: P8.2#O3 — history_bars=false suppresses bars despite a readable history log.
        Path log = tempDir.resolve("history.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.KILLED)));
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "bar mutation", 42, "d1", true));

        String withBars = ReportWriter.write(findings, log,
                ReportConfig.parse("[report.sections]\nhistory_bars = true"));
        String withoutBars = ReportWriter.write(findings, log,
                ReportConfig.parse("[report.sections]\nhistory_bars = false"));

        assertTrue(withBars.contains("title=\"run 1: KILLED\""), "control must render bar cells");
        assertFalse(withoutBars.contains("title=\"run "), "bar cells must be absent when disabled");
        assertTrue(withoutBars.contains("<section id=\"survivable\""), "section must remain");
        assertTrue(withoutBars.contains("<section id=\"totals\""), "totals must remain");
        assertTrue(withoutBars.contains("bar mutation"));
    }

    @Test
    void defaultConfigIsByteIdenticalToNoConfig() {
        // spec: P8.2#I1, P8.2#O6 — the shipped defaults reproduce the pre-P8.2 report exactly.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "counted kill", 42, "k", false),
                finding(MutantStatus.SURVIVED, "plain survivor", 43, "p", false),
                finding(MutantStatus.SURVIVED, "acknowledged survivor", 44, "s", true));

        String noConfig = ReportWriter.write(findings);
        String explicitDefaults = ReportWriter.write(findings, null, ReportConfig.defaults());

        assertEquals(noConfig, explicitDefaults);
        assertEquals(noConfig, ReportWriter.write(findings, null));
        assertTrue(explicitDefaults.contains("<section id=\"totals\""));
        assertTrue(explicitDefaults.contains("<section id=\"survivable\""));
    }
}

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
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Blind acceptance tests for contract P8.1 (report writer: totals + survivable section). */
class ReportWriterTest {

    private static MutantKey key(String operator) {
        return MutantKey.of("hash-" + operator, operator, "delta-" + operator);
    }

    private static MutationFinding finding(
            MutantStatus status,
            String description,
            SurvivableAcknowledgement acknowledgement) {
        String op = description.replaceAll("[^A-Za-z]", "");
        return MutationFinding.of(
                key(op),
                "src/main/java/Payments.java",
                42,
                status,
                description,
                Stake.normal(),
                Set.of(),
                acknowledgement);
    }

    private static SurvivableAcknowledgement ack(String element, String text, Set<String> domains) {
        return new SurvivableAcknowledgement(element, text, domains);
    }

    @Test
    void acknowledgedSurvivorIsExcludedFromTotals() {
        // spec: P8.1#O1 — the acknowledged survivor leaves both counts and the score
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.SURVIVED, "negated conditional", ack("PaymentsTest", "", Set.of())),
                finding(MutantStatus.SURVIVED, "removed call", null),
                finding(MutantStatus.KILLED, "replaced return", null));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("<section id=\"totals\""));
        assertTrue(html.contains("data-killed=\"1\""));
        assertTrue(html.contains("data-survived=\"1\""));
        assertTrue(html.contains("data-acknowledged=\"1\""));
        assertTrue(html.contains("data-score=\"50.0\""));
    }

    @Test
    void inScopeKilledMutantAppearsInSurvivableSection() {
        // spec: P8.1#O2 — a killed in-scope mutant is listed in the section alongside survivors
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "killed in scope", ack("PaymentsTest", "", Set.of())),
                finding(MutantStatus.SURVIVED, "survived in scope", ack("PaymentsTest", "", Set.of())));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("id=\"survivable\""));
        assertTrue(html.contains("killed in scope"));
        assertTrue(html.contains("survived in scope"));
        assertTrue(html.contains("data-status=\"KILLED\""));
        assertTrue(html.contains("data-status=\"SURVIVED\""));
        assertTrue(html.contains("data-killed=\"0\""));
        assertTrue(html.contains("data-survived=\"0\""));
        assertTrue(html.contains("data-acknowledged=\"2\""));
    }

    @Test
    void authorTextIsAdditiveToTheMutationDescription() {
        // spec: P8.1#O3 — the author's text is shown alongside, not instead of, the description
        List<MutationFinding> findings = List.of(
                finding(
                        MutantStatus.SURVIVED,
                        "negated conditional",
                        ack("PaymentsTest#rounding", "keeps the ledger consistent", Set.of())),
                finding(MutantStatus.SURVIVED, "removed call", ack("PaymentsTest", "", Set.of())));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("negated conditional"));
        assertTrue(html.contains("keeps the ledger consistent"));
        assertTrue(html.contains("data-status=\"SURVIVED\""));
    }

    @Test
    void resultsAreGroupedPerDeclaringElement() {
        // spec: P8.1#O4 — each declaring test element has its own element group in the section
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.SURVIVED, "first mutation", ack("PaymentsTest", "", Set.of())),
                finding(
                        MutantStatus.SURVIVED,
                        "second mutation",
                        ack("PaymentsTest#refund", "", Set.of())));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("data-element=\"PaymentsTest\""));
        assertTrue(html.contains("data-element=\"PaymentsTest#refund\""));
        assertTrue(html.contains("class=\"element\""));
        assertTrue(html.contains("first mutation"));
        assertTrue(html.contains("second mutation"));
    }

    @Test
    void deAnnotatedSurvivorDropsOutOfTheSection() {
        // spec: P8.1#O5 — a survivor with no acknowledgement is not listed in the survivable section
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.SURVIVED, "still annotated", ack("PaymentsTest", "", Set.of())),
                finding(MutantStatus.SURVIVED, "de-annotated survivor", null));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("still annotated"));
        assertFalse(html.contains("de-annotated survivor"));
    }

    @Test
    void acknowledgedResultIsListedUnderEveryDeclaringDomain() {
        // spec: P8.1#O6 — one result appears under each @Domain label the declaring element carries
        MutationFinding result = MutationFinding.of(
                key("negatedconditional"),
                "src/main/java/Payments.java",
                42,
                MutantStatus.SURVIVED,
                "negated conditional",
                Stake.normal(),
                Set.of("unrelated"),
                ack("PaymentsTest", "", Set.of("payments", "critical")));

        String html = ReportWriter.write(List.of(result));

        assertTrue(html.contains("class=\"domain\""));
        assertTrue(html.contains("data-domain=\"payments\""));
        assertTrue(html.contains("data-domain=\"critical\""));
        assertTrue(html.contains("negated conditional"));
        assertFalse(html.contains("data-domain=\"unrelated\""));
    }

    @Test
    void timedOutAnnotatedMutantAppearsWithItsVerdict() {
        // spec: P8.1#O7 — a TIMED_OUT in-scope mutant appears in the section carrying its verdict
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.TIMED_OUT, "timed out mutation", ack("PaymentsTest", "", Set.of())),
                finding(MutantStatus.SURVIVED, "survived mutation", ack("PaymentsTest", "", Set.of())));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("timed out mutation"));
        assertTrue(html.contains("survived mutation"));
        assertTrue(html.contains("data-status=\"TIMED_OUT\""));
        assertTrue(html.contains("data-status=\"SURVIVED\""));
    }

    @Test
    void sameInputsRenderDeterministically() {
        // spec: P8.1#I1 — identical inputs produce byte-identical output, independent of list order
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.SURVIVED, "alpha mutation",
                        ack("BetaTest", "", Set.of("payments", "critical"))),
                finding(MutantStatus.KILLED, "beta mutation",
                        ack("AlphaTest#one", "because rounding", Set.of("payments"))),
                finding(MutantStatus.SURVIVED, "gamma mutation", null));

        String first = ReportWriter.write(findings);
        String second = ReportWriter.write(findings);
        String reversed = ReportWriter.write(List.of(
                findings.get(2), findings.get(1), findings.get(0)));

        assertEquals(first, second);
        assertEquals(first, reversed);
    }

    @Test
    void reportWriterDoesNotMutateFindingsOrEmitPitStatistics() {
        // spec: P8.1#I2 — the report adds its own totals; PIT's MutationStatistics line is untouched
        MutationFinding acknowledged = finding(
                MutantStatus.SURVIVED, "negated conditional", ack("PaymentsTest", "", Set.of()));
        List<MutationFinding> findings = List.of(
                acknowledged,
                finding(MutantStatus.KILLED, "replaced return", null));

        String html = ReportWriter.write(findings);

        assertEquals(MutantStatus.SURVIVED, acknowledged.getStatus());
        assertEquals(MutantStatus.KILLED, findings.get(1).getStatus());
        assertFalse(html.contains("MutationStatistics"));
    }

    @Test
    void sectionLineItemDependsOnlyOnTheAcknowledgedResult() {
        // spec: P8.1#I3 — an unrelated result does not change an acknowledged result's line item
        MutationFinding acknowledged = finding(
                MutantStatus.SURVIVED, "negated conditional", ack("PaymentsTest", "", Set.of()));
        MutationFinding unrelated = finding(MutantStatus.KILLED, "unrelated kill", null);

        String alone = ReportWriter.write(List.of(acknowledged));
        String withUnrelated = ReportWriter.write(List.of(acknowledged, unrelated));

        assertEquals(countOf(alone, "negated conditional"), 1);
        assertEquals(countOf(withUnrelated, "negated conditional"), 1);
        assertTrue(alone.contains("data-status=\"SURVIVED\""));
        assertTrue(withUnrelated.contains("data-status=\"SURVIVED\""));
        assertFalse(withUnrelated.contains("unrelated kill"));
    }

    private static int countOf(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while (true) {
            int at = haystack.indexOf(needle, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + needle.length();
        }
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.OperatorRole;
import bradley.pit.accesspath.TypeRole;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The P8.6 rendering surfaces (contract P8.6): the report's taxonomy section and the explain
 * trace's access-path fields, present only when findings carry access-path facts.
 */
class AccessPathReportTest {

    private static AccessPathDecision decision(
            TypeRole role, ApplicabilityPolicy policy, OperatorRole operator, boolean stateRead) {
        return AccessPathDecision.of(
                role, "inferred", operator, policy, "reason:" + role.label(), null, stateRead);
    }

    private static MutationFinding finding(
            String hash, MutantStatus status, TypeRole role, ApplicabilityPolicy policy,
            OperatorRole operator, boolean stateRead) {
        return MutationFinding.of(
                MutantKey.of(hash, operator == OperatorRole.SCREENING
                        ? "bradley.SCREENING_ZERO" : "bradley.FIELD_WRITES", "sig-" + hash),
                "src/Model.java", 10, status, "desc", Stake.normal(), Set.of(), null,
                decision(role, policy, operator, stateRead));
    }

    @Test
    void reportCarriesTheTaxonomySectionAndSuppressionCountsWhenFactsExist() {
        // spec: P8.6#O1, P8.6#O7, P8.6#O10 — the taxonomy section states the classifications and
        // the suppression counts per type role and in total; suppressed and relocated are distinct.
        List<MutationFinding> findings = List.of(
                finding("h1", MutantStatus.SURVIVED, TypeRole.CONFIG_HOLDER,
                        ApplicabilityPolicy.SUPPRESS, OperatorRole.FIELD_WRITE, false),
                finding("h2", MutantStatus.SURVIVED, TypeRole.UNCLASSIFIED,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, false),
                finding("h3", MutantStatus.SURVIVED, TypeRole.PLAIN_SERVICE,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true),
                finding("h4", MutantStatus.SURVIVED, TypeRole.GENERATED,
                        ApplicabilityPolicy.RELOCATE, OperatorRole.FIELD_WRITE, false),
                finding("h5", MutantStatus.KILLED, TypeRole.PLAIN_SERVICE,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true));

        String html = ReportWriter.write(findings);

        assertTrue(html.contains("<section id=\"taxonomy\" data-survived=\"1\""
                        + " data-unfalsifiable=\"2\" data-ineffective=\"0\" data-dead=\"1\""
                        + " data-suppressed=\"1\" data-relocated=\"1\">"),
                "the totals attributes disagree");
        assertTrue(html.contains("<li data-classification=\"SURVIVED\" data-count=\"1\">SURVIVED — write a test</li>"),
                "the SURVIVED row is missing or wrong");
        assertTrue(html.contains("<li data-classification=\"DEAD\" data-count=\"1\">DEAD — delete the code</li>"),
                "the DEAD row is missing or wrong");
        assertTrue(html.contains("<li data-type-role=\"config holder\" data-count=\"1\""
                        + " data-suppressed=\"1\" data-relocated=\"0\">config holder — 1 mutant, 1 suppressed</li>"),
                "the config holder row is missing or wrong");
        assertTrue(html.contains("<li data-type-role=\"generated\" data-count=\"1\""
                        + " data-suppressed=\"0\" data-relocated=\"1\">generated — 1 mutant, 0 suppressed</li>"),
                "the generated row is missing or wrong");
    }

    @Test
    void theTaxonomySectionIsPinnedUserByteForByte() {
        // spec: P8.6#O1, P8.6#O10 — the exact section body for one survivor of each classification
        // and four type roles, so an edit to any append chain is caught.
        List<MutationFinding> findings = List.of(
                finding("h1", MutantStatus.SURVIVED, TypeRole.CONFIG_HOLDER,
                        ApplicabilityPolicy.SUPPRESS, OperatorRole.FIELD_WRITE, false),
                finding("h2", MutantStatus.SURVIVED, TypeRole.UNCLASSIFIED,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, false),
                finding("h3", MutantStatus.SURVIVED, TypeRole.PLAIN_SERVICE,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true),
                finding("h4", MutantStatus.SURVIVED, TypeRole.GENERATED,
                        ApplicabilityPolicy.RELOCATE, OperatorRole.FIELD_WRITE, false));

        String html = ReportWriter.write(findings);

        int at = html.indexOf("<section id=\"taxonomy\"");
        String section = html.substring(at, html.indexOf("</section>\n", at) + "</section>\n".length());
        String expected = "<section id=\"taxonomy\" data-survived=\"1\" data-unfalsifiable=\"2\""
                + " data-ineffective=\"0\" data-dead=\"1\" data-suppressed=\"1\" data-relocated=\"1\">\n"
                + "<h2>Survivor taxonomy</h2>\n"
                + "<p class=\"muted\">1 survived · 2 unfalsifiable · 0 ineffective · 1 dead ·"
                + " 1 suppressed · 1 relocated</p>\n"
                + "<h3>By classification</h3>\n<ul>\n"
                + "<li data-classification=\"SURVIVED\" data-count=\"1\">SURVIVED — write a test</li>\n"
                + "<li data-classification=\"UNFALSIFIABLE\" data-count=\"2\">UNFALSIFIABLE — none —"
                + " not assertable in a unit test</li>\n"
                + "<li data-classification=\"INEFFECTIVE\" data-count=\"0\">INEFFECTIVE — none, or mark"
                + " equivalent</li>\n"
                + "<li data-classification=\"DEAD\" data-count=\"1\">DEAD — delete the code</li>\n"
                + "</ul>\n<h3>By type role</h3>\n<ul>\n"
                + "<li data-type-role=\"plain service\" data-count=\"1\" data-suppressed=\"0\""
                + " data-relocated=\"0\">plain service — 1 mutant, 0 suppressed</li>\n"
                + "<li data-type-role=\"config holder\" data-count=\"1\" data-suppressed=\"1\""
                + " data-relocated=\"0\">config holder — 1 mutant, 1 suppressed</li>\n"
                + "<li data-type-role=\"generated\" data-count=\"1\" data-suppressed=\"0\""
                + " data-relocated=\"1\">generated — 1 mutant, 0 suppressed</li>\n"
                + "<li data-type-role=\"unclassified\" data-count=\"1\" data-suppressed=\"0\""
                + " data-relocated=\"0\">unclassified — 1 mutant, 0 suppressed</li>\n"
                + "</ul>\n</section>\n";
        assertEquals(expected, section, "the taxonomy section body is pinned");
    }

    @Test
    void theSectionIsDeterministicUnderInputReorderAndAbsentWithoutFacts() {
        // spec: P8.6#O10, P8.6#I5 — reordering findings does not move the document, and findings
        // without access-path facts render no taxonomy section at all.
        MutationFinding a = finding("h1", MutantStatus.SURVIVED, TypeRole.CONFIG_HOLDER,
                ApplicabilityPolicy.SUPPRESS, OperatorRole.FIELD_WRITE, false);
        MutationFinding b = finding("h2", MutantStatus.SURVIVED, TypeRole.PLAIN_SERVICE,
                ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true);
        assertEquals(ReportWriter.write(List.of(a, b)), ReportWriter.write(List.of(b, a)),
                "input order must not drift the taxonomy section");

        MutationFinding noFacts = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Foo.java", 1,
                MutantStatus.SURVIVED, "desc");
        assertFalse(ReportWriter.write(List.of(noFacts)).contains("id=\"taxonomy\""),
                "no facts: no taxonomy section");
    }

    @Test
    void traceCarriesAccessPathAndClassificationBetweenKillingTestAndDecidedBy() {
        // spec: P8.6#O11 — the accessPath object and the derived classification follow killingTest
        // and precede decidedBy; a killer's classification is null.
        MutationFinding survivor = finding("h2", MutantStatus.SURVIVED, TypeRole.UNCLASSIFIED,
                ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, false);
        String trace = ExplainPolicy
                .resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                .trace(List.of(survivor), Map.of());

        int killingTest = trace.indexOf("\"killingTest\":null");
        int accessPath = trace.indexOf("\"accessPath\":{");
        int decidedBy = trace.indexOf("\"decidedBy\":");
        assertTrue(killingTest > 0 && accessPath > killingTest && decidedBy > accessPath,
                "accessPath must sit between killingTest and decidedBy: " + trace);
        assertTrue(trace.contains("\"accessPath\":{\"typeRole\":\"unclassified\","
                        + "\"typeRoleReason\":\"inferred\",\"operatorRole\":\"fieldWrite\","
                        + "\"policy\":\"MUTATE\",\"reason\":\"reason:unclassified\","
                        + "\"relocationTarget\":null,\"stateRead\":false}"),
                trace);
        assertTrue(trace.contains("\"classification\":\"DEAD\""), trace);
    }

    @Test
    void traceIsUnchangedForFindingsWithoutFactsAndNullsAKillersClassification() {
        // spec: P8.6#O11, P8.6#O9, P8.6#I5 — no facts means no accessPath key; a killed finding
        // with facts gets classification null.
        MutationFinding killed = finding("h5", MutantStatus.KILLED, TypeRole.PLAIN_SERVICE,
                ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true);
        String trace = ExplainPolicy
                .resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                .trace(List.of(killed), Map.of());
        assertTrue(trace.contains("\"classification\":null"), trace);

        MutationFinding noFacts = MutationFinding.of(
                MutantKey.of("h1", "bradley.SCREENING_ZERO", "d1"), "src/Foo.java", 1,
                MutantStatus.SURVIVED, "desc");
        String plain = ExplainPolicy
                .resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                .trace(List.of(noFacts), Map.of());
        assertFalse(plain.contains("\"accessPath\""), plain);
        assertFalse(plain.contains("\"classification\""), plain);
    }
}

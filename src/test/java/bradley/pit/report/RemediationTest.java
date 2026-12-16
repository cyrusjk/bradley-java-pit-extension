/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

/** The per-status remediation derivation and its renders (contract R2). */
class RemediationTest {

    private static AccessPathDecision decision(
            TypeRole role, ApplicabilityPolicy policy, OperatorRole operator, boolean stateRead) {
        return AccessPathDecision.of(role, "inferred", operator, policy, "reason", null, stateRead);
    }

    private static MutationFinding finding(
            String hash, String op, String delta, MutantStatus status, AccessPathDecision path) {
        return MutationFinding.of(MutantKey.of(hash, op, delta), "Foo.java", 10, status,
                "desc", Stake.normal(), Set.of(), null, path);
    }

    private static MutationFinding survivor(String hash, String delta, TypeRole role,
            ApplicabilityPolicy policy, OperatorRole operator, boolean stateRead) {
        return finding(hash, operator == OperatorRole.SCREENING
                        ? "bradley.SCREENING_ZERO" : "bradley.FIELD_WRITES",
                delta, MutantStatus.SURVIVED, decision(role, policy, operator, stateRead));
    }

    @Test
    void survivedActionIsWriteATestForAPlainServiceOrNoFacts() {
        // spec: R2#O1 — a SURVIVED classification yields the exact §5 action "write a test" with a
        // reason naming the classification; the same holds for a survivor without access-path facts.
        Remediation plain = Taxonomy.remediation(
                survivor("h", "d", TypeRole.PLAIN_SERVICE, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, true), Set.of());
        assertEquals("write a test", plain.getAction());
        assertEquals("taxonomy SURVIVED", plain.getReason());

        Remediation noFacts = Taxonomy.remediation(
                finding("h2", "bradley.FIELD_WRITES", "d2", MutantStatus.SURVIVED, null), Set.of());
        assertEquals("write a test", noFacts.getAction());
        assertEquals("taxonomy SURVIVED", noFacts.getReason());
    }

    @Test
    void suppressedSurvivorYieldsTheUnfalsifiableAction() {
        // spec: R2#O2 — a survivor the matrix suppresses is UNFALSIFIABLE; its status alone would
        // have read write a test.
        Remediation suppressed = Taxonomy.remediation(
                survivor("h", "d", TypeRole.CONFIG_HOLDER, ApplicabilityPolicy.SUPPRESS,
                        OperatorRole.FIELD_WRITE, false), Set.of());
        assertEquals("none — not assertable in a unit test", suppressed.getAction());
        assertEquals("taxonomy UNFALSIFIABLE", suppressed.getReason());

        Remediation mutated = Taxonomy.remediation(
                survivor("h2", "d2", TypeRole.PLAIN_SERVICE, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, true), Set.of());
        assertEquals("write a test", mutated.getAction());
    }

    @Test
    void relocatedSurvivorYieldsTheUnfalsifiableActionToo() {
        // spec: R2#O3 — a relocated survivor (generated type field write) is UNFALSIFIABLE just
        // like a suppressed one; RELOCATE must not fall through to the SURVIVED action.
        Remediation relocated = Taxonomy.remediation(
                survivor("h", "d", TypeRole.GENERATED, ApplicabilityPolicy.RELOCATE,
                        OperatorRole.FIELD_WRITE, false), Set.of());
        assertEquals("none — not assertable in a unit test", relocated.getAction());
        assertEquals("taxonomy UNFALSIFIABLE", relocated.getReason());
    }

    @Test
    void deadSurvivorYieldsDeleteTheCode() {
        // spec: R2#O4 — a field-write survivor on a mutating policy whose state nothing reads is
        // DEAD; a state that is read stays SURVIVED.
        Remediation dead = Taxonomy.remediation(
                survivor("h", "d", TypeRole.UNCLASSIFIED, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, false), Set.of());
        assertEquals("delete the code", dead.getAction());
        assertEquals("taxonomy DEAD", dead.getReason());

        Remediation read = Taxonomy.remediation(
                survivor("h2", "d2", TypeRole.PLAIN_SERVICE, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, true), Set.of());
        assertEquals("write a test", read.getAction());
    }

    @Test
    void duplicateDeltaSignatureYieldsTheIneffectiveAction() {
        // spec: R2#O5 — two surviving findings in the same method with the same delta signature are
        // INEFFECTIVE; a third with a distinct signature stays SURVIVED.
        MutationFinding first = survivor("h", "d", TypeRole.PLAIN_SERVICE,
                ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true);
        MutationFinding duplicate = finding("h", "bradley.SCREENING_ZERO", "d",
                MutantStatus.SURVIVED, null);
        MutationFinding distinct = survivor("h", "other", TypeRole.PLAIN_SERVICE,
                ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, true);
        Set<String> duplicates =
                Taxonomy.duplicateDeltaSignatures(List.of(first, duplicate, distinct));

        assertEquals("none, or mark equivalent",
                Taxonomy.remediation(first, duplicates).getAction());
        assertEquals("none, or mark equivalent",
                Taxonomy.remediation(duplicate, duplicates).getAction());
        assertEquals("write a test", Taxonomy.remediation(distinct, duplicates).getAction());
    }

    @Test
    void nonSurvivorsDefaultToTheSafeActionWithTheirStatusNamed() {
        // spec: R2#O6 — every non-survivor status and any finding without a classification carries
        // the safe SURVIVED action, with a reason naming its status; the remediation is never
        // empty and the killed finding still carries one.
        for (MutantStatus status : MutantStatus.values()) {
            if (status == MutantStatus.SURVIVED) {
                continue;
            }
            Remediation remediation = Taxonomy.remediation(
                    finding("h", "bradley.FIELD_WRITES", "d", status, null), Set.of());
            assertNotNull(remediation);
            assertEquals("write a test", remediation.getAction(), status.name());
            assertFalse(remediation.getReason().isEmpty(), status.name());
            assertTrue(remediation.getReason().contains(status.name()),
                    status.name() + ": reason should name the status, got " + remediation.getReason());
        }
        Remediation killed = Taxonomy.remediation(
                finding("h", "bradley.FIELD_WRITES", "d", MutantStatus.KILLED, null), Set.of());
        assertEquals("no taxonomy classification for status KILLED: default to the safe action",
                killed.getReason());
    }

    @Test
    void coverageTabRendersEachFindingsOwnActionSpan() {
        // spec: R2#O8 — the Coverage tab annotates every finding on a line with its own action span
        // carrying data-reviewer-action and data-reason; a killed and a DEAD survivor on one line
        // show distinct actions.
        MutationFinding killed = finding("h1", "bradley.REPLACE_RETURNS", "d1",
                MutantStatus.KILLED, null);
        MutationFinding dead = finding("h2", "bradley.FIELD_WRITES", "d2",
                MutantStatus.SURVIVED, decision(TypeRole.UNCLASSIFIED,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, false));
        List<MutationFinding> all = List.of(killed, dead);
        ClassCoverage coverage = ClassCoverage.of(
                "p.Model", null, List.of(10), List.of(10));

        String html = CoverageTab.render(List.of(coverage), Map.of("p.Model", all), all);

        assertTrue(html.contains("<span class=\"status status-KILLED\">KILLED</span> "
                        + "<span class=\"desc\">desc</span> "
                        + "<span class=\"loc\">bradley.REPLACE_RETURNS</span> "
                        + "<span class=\"action\" data-reviewer-action=\"write a test\""
                        + " data-reason=\"no taxonomy classification for status KILLED:"
                        + " default to the safe action\">write a test</span> "),
                "the killed finding carries the safe default action span:\n" + html);
        assertTrue(html.contains("<span class=\"status status-SURVIVED\">SURVIVED</span> "
                        + "<span class=\"desc\">desc</span> "
                        + "<span class=\"loc\">bradley.FIELD_WRITES</span> "
                        + "<span class=\"action\" data-reviewer-action=\"delete the code\""
                        + " data-reason=\"taxonomy DEAD\">delete the code</span> "),
                "the DEAD survivor carries its own action span:\n" + html);
    }

    @Test
    void sarifResultPropertiesCarryTheRemediationDerivedOverTheFullFindingSet() {
        // spec: R2#O9 — the SARIF result's bradley/reviewerAction and bradley/remediationReason
        // equal the derivation over the full finding set; a killed mutant sharing a survivor's
        // delta signature still makes the pair INEFFECTIVE.
        MutationFinding killed = finding("h", "bradley.FIELD_WRITES", "d",
                MutantStatus.KILLED, null);
        MutationFinding survivor = finding("h", "bradley.SCREENING_ZERO", "d",
                MutantStatus.SURVIVED, null);
        MutationFinding plain = finding("h2", "bradley.SCREENING_ZERO", "d2",
                MutantStatus.SURVIVED, null);
        List<MutationFinding> all = List.of(killed, survivor, plain);
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(all);

        @SuppressWarnings("unchecked")
        Map<String, Object> doc = (Map<String, Object>) Json.parse(
                SarifWriter.write(all, "bradley"));
        @SuppressWarnings("unchecked")
        List<Object> results = (List<Object>) ((Map<String, Object>)
                ((List<Object>) doc.get("runs")).get(0)).get("results");
        assertEquals(2, results.size(), "the killed mutant contributes no SARIF result");
        for (Object raw : results) {
            @SuppressWarnings("unchecked")
            Map<String, Object> result = (Map<String, Object>) raw;
            String op = (String) result.get("ruleId");
            MutationFinding source = "bradley.SCREENING_ZERO".equals(op) && result
                    .get("partialFingerprints") != null
                    && ((Map<?, ?>) result.get("partialFingerprints"))
                            .get("bradley/methodContentHash").equals("h")
                    ? survivor : plain;
            Remediation expected = Taxonomy.remediation(source, duplicates);
            @SuppressWarnings("unchecked")
            Map<String, Object> properties = (Map<String, Object>) result.get("properties");
            assertEquals(expected.getAction(), properties.get("bradley/reviewerAction"));
            assertEquals(expected.getReason(), properties.get("bradley/remediationReason"));
        }
        assertNotNull(results.get(0));
    }

    @Test
    void explainTraceCarriesTheRemediationDerivedOverTheFullFindingSet() {
        // spec: R2#O10 — every explain-trace mutant record carries remediation:{action,reason}
        // computed over the full finding set (duplicates included), matching the derivation the
        // findings record and SARIF use; the killed finding still carries one.
        MutationFinding killed = finding("h", "bradley.FIELD_WRITES", "d",
                MutantStatus.KILLED, null);
        MutationFinding duplicate = finding("h", "bradley.SCREENING_ZERO", "d",
                MutantStatus.SURVIVED, null);
        MutationFinding plain = finding("h2", "bradley.SCREENING_ZERO", "d2",
                MutantStatus.SURVIVED, null);
        MutationFinding dead = finding("h3", "bradley.FIELD_WRITES", "d3",
                MutantStatus.SURVIVED, decision(TypeRole.UNCLASSIFIED,
                        ApplicabilityPolicy.MUTATE, OperatorRole.FIELD_WRITE, false));
        List<MutationFinding> all = List.of(killed, duplicate, plain, dead);
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(all);

        List<String> lines = ExplainPolicy
                .resolve(null, null, null, ReportConfig.defaults(), "report-dir")
                .trace(all, Map.of()).lines().collect(java.util.stream.Collectors.toList());
        assertEquals(5, lines.size(), "one policy record plus one record per finding");
        for (int i = 0; i < all.size(); i++) {
            @SuppressWarnings("unchecked")
            Map<String, Object> record = (Map<String, Object>) Json.parse(lines.get(i + 1));
            @SuppressWarnings("unchecked")
            Map<String, Object> remediation = (Map<String, Object>) record.get("remediation");
            assertNotNull(remediation, lines.get(i + 1));
            Remediation expected = Taxonomy.remediation(all.get(i), duplicates);
            assertEquals(expected.getAction(), remediation.get("action"), lines.get(i + 1));
            assertEquals(expected.getReason(), remediation.get("reason"), lines.get(i + 1));
        }
    }
}

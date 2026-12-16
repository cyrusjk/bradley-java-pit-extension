/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The findings.jsonl remediation field (contract R2). */
class FindingsRemediationTest {

    private static MutationFinding finding(String hash, String op, String delta,
            MutantStatus status) {
        return MutationFinding.of(MutantKey.of(hash, op, delta), "src/Model.java", 10, status,
                "desc", Stake.normal());
    }

    @Test
    void everyFindingsLineCarriesTheRemediationDerivedOverTheFullFindingSet() {
        // spec: R2#O7 — every findings line (killed included) ends with remediation:{action,reason}
        // equal to the derivation over the full finding set; the duplicate-delta pair is
        // INEFFECTIVE while a distinct survivor stays SURVIVED.
        MutationFinding killed = finding("hk", "bradley.FIELD_WRITES", "dk",
                MutantStatus.KILLED);
        MutationFinding plain = finding("hp", "bradley.SCREENING_ZERO", "dp",
                MutantStatus.SURVIVED);
        MutationFinding dupA = finding("hd", "bradley.FIELD_WRITES", "dx",
                MutantStatus.SURVIVED);
        MutationFinding dupB = finding("hd", "bradley.SCREENING_ZERO", "dx",
                MutantStatus.SURVIVED);

        List<String> lines = CollectorListenerFactory
                .renderFindings(List.of(killed, plain, dupA, dupB))
                .lines().collect(Collectors.toList());

        assertEquals(4, lines.size());
        assertTrue(lines.get(0).endsWith(",\"remediation\":{\"action\":\"write a test\","
                        + "\"reason\":\"no taxonomy classification for status KILLED:"
                        + " default to the safe action\"}}"),
                lines.get(0));
        assertTrue(lines.get(1).endsWith(",\"remediation\":{\"action\":\"write a test\","
                        + "\"reason\":\"taxonomy SURVIVED\"}}"),
                lines.get(1));
        assertTrue(lines.get(2).endsWith(",\"remediation\":{\"action\":\"none, or mark equivalent\","
                        + "\"reason\":\"taxonomy INEFFECTIVE\"}}"),
                lines.get(2));
        assertTrue(lines.get(3).endsWith(",\"remediation\":{\"action\":\"none, or mark equivalent\","
                        + "\"reason\":\"taxonomy INEFFECTIVE\"}}"),
                lines.get(3));
    }
}

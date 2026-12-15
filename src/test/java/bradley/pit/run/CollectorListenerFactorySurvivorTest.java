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
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Kills the surviving factory mutants that the existing lifecycle tests do not observe. */
class CollectorListenerFactorySurvivorTest {

    @Test
    void renderFindingsSeparatesMultiDomainValuesWithAComma() {
        // spec: P5.4 Amendment 1 — a multi-domain finding's domains array is comma-separated.
        MutationFinding finding = MutationFinding.of(
                MutantKey.of("h", "bradley.SCREENING_ZERO", "d"), "src/Fixture.java", 10,
                MutantStatus.SURVIVED, "replaced 0 with 1", Stake.normal(),
                Set.of("payments", "critical"));

        String json = CollectorListenerFactory.renderFindings(List.of(finding));

        assertTrue(json.contains("\"payments\",\"critical\"") || json.contains("\"critical\",\"payments\""),
                json);
    }

    @Test
    void parseThresholdsSkipsWhitespaceOnlyEntries() {
        // spec: P7.3#O7 — the pair is trimmed before the empty-entry check, so a blank comma slot
        // is skipped rather than rejected as a malformed domain=count.
        Map<String, Integer> thresholds =
                CollectorListenerFactory.parseThresholds("payments=5, , other=3");

        assertEquals(2, thresholds.size());
        assertEquals(5, thresholds.get("payments"));
        assertEquals(3, thresholds.get("other"));
    }
}

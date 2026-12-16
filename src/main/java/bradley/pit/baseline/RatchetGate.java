/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The ratchet gate: fails only on a regression — a mutant KILLED in the baseline and not KILLED now.
 */
public final class RatchetGate {

    private RatchetGate() {}

    /**
     * Checks the current results against the baseline for regressions.
     *
     * @param current the current run's results
     * @param baseline the baseline snapshot
     * @return the ratchet outcome with the regressed keys, sorted deterministically
     */
    public static RatchetResult check(Map<MutantKey, MutantResult> current, Baseline baseline) {
        List<MutantKey> regressions = new ArrayList<>();
        for (Map.Entry<MutantKey, MutantResult> entry : baseline.getResults().entrySet()) {
            if (entry.getValue().getStatus() != MutantStatus.KILLED) {
                continue;
            }
            MutantResult currentResult = current.get(entry.getKey());
            if (currentResult != null && currentResult.getStatus() != MutantStatus.KILLED) {
                regressions.add(entry.getKey());
            }
        }
        regressions.sort(Comparator.comparing(MutantKey::getOperatorId)
                .thenComparing(MutantKey::getDeltaSignature)
                .thenComparing(MutantKey::getMethodContentHash));
        return RatchetResult.of(regressions.isEmpty(), regressions);
    }
}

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

    public static RatchetResult check(Map<MutantKey, MutantResult> current, Baseline baseline) {
        List<MutantKey> regressions = new ArrayList<>();
        for (Map.Entry<MutantKey, MutantResult> entry : baseline.results().entrySet()) {
            if (entry.getValue().status() != MutantStatus.KILLED) {
                continue;
            }
            MutantResult currentResult = current.get(entry.getKey());
            if (currentResult != null && currentResult.status() != MutantStatus.KILLED) {
                regressions.add(entry.getKey());
            }
        }
        regressions.sort(Comparator.comparing(MutantKey::operatorId)
                .thenComparing(MutantKey::deltaSignature)
                .thenComparing(MutantKey::methodContentHash));
        return RatchetResult.of(regressions.isEmpty(), regressions);
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantKey;
import java.util.List;
import java.util.Map;

/**
 * The longitudinal analyses of DESIGN §6.3, computed over a {@link HistoryStore}: the stable-survivor
 * ledger (and each survivor's age), and per-operator yield. All are derived from the reconstructed
 * snapshots, never read from a stored marker.
 */
public final class HistoryAnalyses {

    private HistoryAnalyses() {}

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when of() is S5
    public static HistoryAnalyses of(HistoryStore store) {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — of() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when stableSurvivors() is S5
    public List<MutantRef> stableSurvivors(int minRuns) {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — stableSurvivors() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when survivorAge() is S5
    public Map<MutantKey, Integer> survivorAge() {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — survivorAge() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when operatorYield() is S5
    public Map<String, OperatorYield> operatorYield() {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — operatorYield() is S5");
    }
}

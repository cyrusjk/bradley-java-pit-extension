/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantKey;
import java.util.Map;

/**
 * Computes the delta between two runs: given the previous and current mutant→result maps, emit the
 * status transitions and newly-introduced mutants — or a re-baseline when the config changed.
 */
public final class TransitionComputation {

    private TransitionComputation() {}

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when compute() is S5
    public static RunDelta compute(
            String previousConfigHash,
            String currentConfigHash,
            Map<MutantKey, MutantResult> previous,
            Map<MutantKey, MutantResult> current) {
        throw new UnsupportedOperationException("P4.2 S1 skeleton — compute() is S5");
    }
}

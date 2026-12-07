/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.history.MutantResult;
import bradley.pit.identity.MutantKey;
import java.util.Map;

/**
 * Classifies every mutant in either the current map or the baseline into one of the four
 * {@link BaselineState}s.
 */
public final class BaselineDiff {

    private BaselineDiff() {}

    @SuppressWarnings("DoNotCallSuggester")
    public static BaselineDiff of(Map<MutantKey, MutantResult> current, Baseline baseline) {
        throw new UnsupportedOperationException("P5.3 S1 skeleton — of() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester")
    public BaselineState state(MutantKey key) {
        throw new UnsupportedOperationException("P5.3 S1 skeleton — state() is S5");
    }
}

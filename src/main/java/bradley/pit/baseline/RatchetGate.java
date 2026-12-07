/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.history.MutantResult;
import bradley.pit.identity.MutantKey;
import java.util.Map;

/**
 * The ratchet gate: fails only on a regression — a mutant KILLED in the baseline and not KILLED now.
 */
public final class RatchetGate {

    private RatchetGate() {}

    @SuppressWarnings("DoNotCallSuggester")
    public static RatchetResult check(Map<MutantKey, MutantResult> current, Baseline baseline) {
        throw new UnsupportedOperationException("P5.3 S1 skeleton — check() is S5");
    }
}

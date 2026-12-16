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
 * {@link BaselineState}s. The state is direction-agnostic (a change in either direction is
 * {@code UPDATED}); the direction is the ratchet gate's concern, since it reads both maps.
 */
public final class BaselineDiff {

    private final Map<MutantKey, MutantResult> current;
    private final Map<MutantKey, MutantResult> baseline;

    private BaselineDiff(Map<MutantKey, MutantResult> current, Map<MutantKey, MutantResult> baseline) {
        this.current = Map.copyOf(current);
        this.baseline = baseline;
    }

    /**
     * Compares the current run's results against a baseline snapshot.
     *
     * @param current the current run's results
     * @param baseline the baseline snapshot
     * @return the diff
     */
    public static BaselineDiff of(Map<MutantKey, MutantResult> current, Baseline baseline) {
        return new BaselineDiff(current, baseline.getResults());
    }

    /**
     * The baseline state of one key.
     *
     * @param key the mutant key
     * @return its baseline state
     * @throws IllegalArgumentException when the key is in neither map
     */
    public BaselineState state(MutantKey key) {
        MutantResult currentResult = current.get(key);
        MutantResult baselineResult = baseline.get(key);
        if (currentResult == null && baselineResult == null) {
            throw new IllegalArgumentException("key in neither map: " + key);
        }
        if (currentResult == null) {
            return BaselineState.ABSENT;
        }
        if (baselineResult == null) {
            return BaselineState.NEW;
        }
        return currentResult.getStatus() == baselineResult.getStatus()
                ? BaselineState.UNCHANGED
                : BaselineState.UPDATED;
    }
}

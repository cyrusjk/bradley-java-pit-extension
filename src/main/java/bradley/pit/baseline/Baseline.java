/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.history.MutantResult;
import bradley.pit.identity.MutantKey;
import java.nio.file.Path;
import java.util.Map;

/**
 * The prior run's mutant→result map: the single source of truth for "what was covered last time".
 */
public final class Baseline {

    private final Map<MutantKey, MutantResult> results;

    private Baseline(Map<MutantKey, MutantResult> results) {
        this.results = Map.copyOf(results);
    }

    public static Baseline of(Map<MutantKey, MutantResult> results) {
        return new Baseline(results);
    }

    @SuppressWarnings("DoNotCallSuggester")
    public static Baseline load(Path path) {
        throw new UnsupportedOperationException("P5.3 S1 skeleton — load() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester")
    public void write(Path path) {
        throw new UnsupportedOperationException("P5.3 S1 skeleton — write() is S5");
    }

    public Map<MutantKey, MutantResult> results() {
        return results;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.annotations.StakeLevel;
import bradley.pit.identity.MutantKey;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The reconstructed state of one run: its header, the full mutant→result map at that run, and the
 * mutation score derived from it. {@code score} is {@code KILLED / (KILLED + SURVIVED)}; the
 * "broken" statuses ({@code TIMED_OUT}, {@code MEMORY_ERROR}, {@code NON_VIABLE}, {@code RUN_ERROR}),
 * {@code NO_COVERAGE}, IGNORABLE findings (P7.1 O8), and acknowledged results (P7.2) are excluded
 * from both counts.
 */
public final class RunSnapshot {

    private final RunHeader header;
    private final Map<MutantKey, MutantResult> results;

    RunSnapshot(RunHeader header, Map<MutantKey, MutantResult> results) {
        this.header = header;
        // Preserve the caller's order: Map.copyOf salts iteration per JVM, leaking non-determinism
        // into any caller that iterates the snapshot without re-sorting (e.g. HistoryAnalyses).
        this.results = Collections.unmodifiableMap(new LinkedHashMap<>(results));
    }

    public RunHeader getHeader() {
        return header;
    }

    public Map<MutantKey, MutantResult> getResults() {
        return results;
    }

    public double getScore() {
        int killed = 0;
        int survived = 0;
        for (MutantResult result : results.values()) {
            // IGNORABLE findings are excluded from the main stats (P7.1 O8), matching the live run.
            if (result.getLevel() == StakeLevel.IGNORABLE) {
                continue;
            }
            // An acknowledged result (an in-scope @Survivable covers the operator) leaves the
            // totals (P7.2); the survivable report section owns it.
            if (result.getAcknowledged()) {
                continue;
            }
            if (result.getStatus() == MutantStatus.KILLED) {
                killed++;
            } else if (result.getStatus() == MutantStatus.SURVIVED) {
                survived++;
            }
        }
        int denominator = killed + survived;
        return denominator == 0 ? 0.0 : (double) killed / denominator;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import bradley.pit.history.MutantStatus;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One mutation run's aggregate metrics, as recorded in the long-term series (contract P6.6). A value
 * object: {@link #of} validates that {@code mutantTotal} equals the sum of the {@code statuses} counts
 * (every mutant has exactly one status), then the accessors return the stored values.
 */
public final class MetricsEvent {

    private final String timestamp;
    private final String commit;
    private final long durationMs;
    private final int mutantTotal;
    private final double score;
    private final double coverage;
    private final Map<MutantStatus, Integer> statuses;

    private MetricsEvent(String timestamp, String commit, long durationMs, int mutantTotal,
            double score, double coverage, Map<MutantStatus, Integer> statuses) {
        this.timestamp = timestamp;
        this.commit = commit;
        this.durationMs = durationMs;
        this.mutantTotal = mutantTotal;
        this.score = score;
        this.coverage = coverage;
        this.statuses = new LinkedHashMap<>(statuses);
    }

    public static MetricsEvent of(String timestamp, String commit, long durationMs,
            int mutantTotal, double score, double coverage, Map<MutantStatus, Integer> statuses) {
        int sum = 0;
        for (Integer count : statuses.values()) {
            sum += count;
        }
        if (sum != mutantTotal) {
            throw new IllegalArgumentException(
                    "mutantTotal " + mutantTotal + " != sum of statuses " + sum);
        }
        return new MetricsEvent(timestamp, commit, durationMs, mutantTotal, score, coverage, statuses);
    }

    public String timestamp() {
        return timestamp;
    }

    public String commit() {
        return commit;
    }

    public long durationMs() {
        return durationMs;
    }

    public int mutantTotal() {
        return mutantTotal;
    }

    public double score() {
        return score;
    }

    public double coverage() {
        return coverage;
    }

    public Map<MutantStatus, Integer> statuses() {
        return Collections.unmodifiableMap(statuses);
    }
}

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
 * One mutation run's aggregate metrics, as recorded in the mutation series (contract P6.6). A value
 * object: {@link #of} derives {@code mutantTotal} as the sum of the {@code statuses} counts (every
 * mutant has exactly one status), so the two can never disagree. Coverage is not here — it is its
 * own series ({@link CoverageEvent}).
 */
public final class MetricsEvent {

    private final String timestamp;
    private final String commit;
    private final long durationMs;
    private final long mutantTotal;
    private final double score;
    private final Map<MutantStatus, Integer> statuses;

    private MetricsEvent(String timestamp, String commit, long durationMs, long mutantTotal,
            double score, Map<MutantStatus, Integer> statuses) {
        this.timestamp = timestamp;
        this.commit = commit;
        this.durationMs = durationMs;
        this.mutantTotal = mutantTotal;
        this.score = score;
        this.statuses = new LinkedHashMap<>(statuses);
    }

    public static MetricsEvent of(String timestamp, String commit, long durationMs,
            double score, Map<MutantStatus, Integer> statuses) {
        long total = 0;
        for (Integer count : statuses.values()) {
            total += count;
        }
        return new MetricsEvent(timestamp, commit, durationMs, total, score, statuses);
    }

    public String getTimestamp() {
        return timestamp;
    }

    public String getCommit() {
        return commit;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public long getMutantTotal() {
        return mutantTotal;
    }

    public double getScore() {
        return score;
    }

    public Map<MutantStatus, Integer> getStatuses() {
        return Collections.unmodifiableMap(statuses);
    }
}
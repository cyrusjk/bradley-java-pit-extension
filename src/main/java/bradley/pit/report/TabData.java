/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.RunDelta;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * The inputs the three-tab report (contract R5) renders beyond the findings: the run's per-class
 * coverage, the findings grouped by the class they mutate, the coverage series path to read for
 * prior runs, and the current run's delta against the delta log's last recorded state. A value
 * object; every field is best effort — a null or empty field renders its tab's absent state, never
 * a failure (the P8.3 log-read precedent).
 */
public final class TabData {

    private final List<ClassCoverage> coverage;
    private final Map<String, List<MutationFinding>> findingsByClass;
    private final @Nullable String coverageSeriesPath;
    private final @Nullable RunDelta currentDelta;

    private TabData(
            List<ClassCoverage> coverage,
            Map<String, List<MutationFinding>> findingsByClass,
            @Nullable String coverageSeriesPath,
            @Nullable RunDelta currentDelta) {
        this.coverage = List.copyOf(coverage);
        this.findingsByClass = Map.copyOf(findingsByClass);
        this.coverageSeriesPath = coverageSeriesPath;
        this.currentDelta = currentDelta;
    }

    public static TabData of(
            List<ClassCoverage> coverage,
            Map<String, List<MutationFinding>> findingsByClass,
            @Nullable String coverageSeriesPath,
            @Nullable RunDelta currentDelta) {
        return new TabData(coverage, findingsByClass, coverageSeriesPath, currentDelta);
    }

    public List<ClassCoverage> getCoverage() {
        return coverage;
    }

    public Map<String, List<MutationFinding>> getFindingsByClass() {
        return findingsByClass;
    }

    public @Nullable String getCoverageSeriesPath() {
        return coverageSeriesPath;
    }

    /**
     * The current run's delta against the log's last recorded state — exactly what the run appends
     * to the log — or null when no log is wired, the log is unreadable, or the log holds no run
     * yet. The Deltas tab's current-run section reads this; the log's own prior runs are read
     * separately from the log.
     */
    public @Nullable RunDelta getCurrentDelta() {
        return currentDelta;
    }
}
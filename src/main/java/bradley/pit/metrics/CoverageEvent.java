/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

/**
 * One class's line coverage at the end of a run (contract P6.6, coverage series). A value object:
 * {@link #of} stores the raw facts — the class name and its covered/total code lines — and the ratio
 * (covered ÷ total) and any run-level aggregate are derived downstream, never stored.
 */
public final class CoverageEvent {

    private final String timestamp;
    private final String commit;
    private final String className;
    private final int coveredLines;
    private final int totalLines;

    private CoverageEvent(String timestamp, String commit, String className,
            int coveredLines, int totalLines) {
        this.timestamp = timestamp;
        this.commit = commit;
        this.className = className;
        this.coveredLines = coveredLines;
        this.totalLines = totalLines;
    }

    public static CoverageEvent of(String timestamp, String commit, String className,
            int coveredLines, int totalLines) {
        return new CoverageEvent(timestamp, commit, className, coveredLines, totalLines);
    }

    public String getTimestamp() {
        return timestamp;
    }

    public String getCommit() {
        return commit;
    }

    public String getClassName() {
        return className;
    }

    public int getCoveredLines() {
        return coveredLines;
    }

    public int getTotalLines() {
        return totalLines;
    }
}

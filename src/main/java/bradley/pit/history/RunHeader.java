/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** One run's metadata, written once at the head of the run's records. */
public final class RunHeader {

    private final String runId;
    private final @Nullable String commit;
    private final @Nullable String baseCommit;
    private final String configHash;
    private final int schema;
    private final String tool;
    private final long durationMs;
    private final String timestamp;

    private RunHeader(
            String runId, @Nullable String commit, @Nullable String baseCommit, String configHash,
            int schema, String tool, long durationMs, String timestamp) {
        this.runId = runId;
        this.commit = commit;
        this.baseCommit = baseCommit;
        this.configHash = configHash;
        this.schema = schema;
        this.tool = tool;
        this.durationMs = durationMs;
        this.timestamp = timestamp;
    }

    public static RunHeader of(
            String runId, @Nullable String commit, @Nullable String baseCommit, String configHash,
            int schema, String tool, long durationMs, String timestamp) {
        return new RunHeader(runId, commit, baseCommit, configHash, schema, tool, durationMs, timestamp);
    }

    public String getRunId() {
        return runId;
    }

    /** The run's commit, or null when git is unavailable (a non-repository working directory). */
    public @Nullable String getCommit() {
        return commit;
    }

    /** The previous run's commit, or null on the first run (no prior baseline to chain from). */
    public @Nullable String baseCommit() {
        return baseCommit;
    }

    public String getConfigHash() {
        return configHash;
    }

    public int getSchema() {
        return schema;
    }

    public String getTool() {
        return tool;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public String getTimestamp() {
        return timestamp;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RunHeader)) {
            return false;
        }
        RunHeader that = (RunHeader) other;
        return schema == that.schema
                && durationMs == that.durationMs
                && runId.equals(that.runId)
                && Objects.equals(commit, that.commit)
                && Objects.equals(baseCommit, that.baseCommit)
                && configHash.equals(that.configHash)
                && tool.equals(that.tool)
                && timestamp.equals(that.timestamp);
    }

    @Override
    public int hashCode() {
        return Objects.hash(runId, commit, baseCommit, configHash, schema, tool, durationMs, timestamp);
    }

    @Override
    public String toString() {
        return runId + " " + commit + " " + configHash;
    }
}

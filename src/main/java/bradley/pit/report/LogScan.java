/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.Json;
import bradley.pit.history.MutantStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One scan of the delta log for the Deltas and Trends tabs (contract R5): the per-run record
 * counts — verdict changes, fixes, introductions, removals — plus each run's config hash and
 * timestamp. {@link bradley.pit.history.HistoryStore} reconstructs the state but keeps no per-run
 * record counts; this is the log's own accounting, read best effort — an absent or unreadable log
 * yields null and the tabs render their absent state (the P8.3 failure behaviour).
 */
final class LogScan {

    private final List<Run> runs;

    private LogScan(List<Run> runs) {
        this.runs = List.copyOf(runs);
    }

    /** The log's runs in log order, or null when the log is absent or unreadable. */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the best-effort read is the contract
    static @Nullable LogScan load(@Nullable Path log) {
        if (null == log || !Files.exists(log)) {
            return null;
        }
        try {
            List<Run> runs = new ArrayList<>();
            for (String line : Files.readAllLines(log)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                Map<String, Object> record = asMap(Json.parse(trimmed));
                if (record.containsKey("run")) {
                    runs.add(new Run(str(record, "configHash"), str(record, "timestamp")));
                } else if (!runs.isEmpty()) {
                    Run current = runs.get(runs.size() - 1);
                    if (record.containsKey("from")) {
                        String from = str(record, "from");
                        String to = str(record, "to");
                        if (!from.equals(to)) {
                            current.verdictChanges++;
                            if (MutantStatus.KILLED.name().equals(to)
                                    && !MutantStatus.KILLED.name().equals(from)) {
                                current.fixed++;
                            }
                        }
                    } else if (record.containsKey("new")) {
                        current.added++;
                    } else if (record.containsKey("removed")) {
                        current.removed++;
                    }
                }
            }
            return new LogScan(runs);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    List<Run> getRuns() {
        return runs;
    }

    /** One log run's record counts and header facts. */
    static final class Run {
        private final String configHash;
        private final String timestamp;
        private int verdictChanges;
        private int fixed;
        private int added;
        private int removed;

        Run(String configHash, String timestamp) {
            this.configHash = configHash;
            this.timestamp = timestamp;
        }

        String getConfigHash() {
            return configHash;
        }

        String getTimestamp() {
            return timestamp;
        }

        int getVerdictChanges() {
            return verdictChanges;
        }

        int getFixed() {
            return fixed;
        }

        int getAdded() {
            return added;
        }

        int getRemoved() {
            return removed;
        }
    }

    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("expected a JSON object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) value;
        return map;
    }

    private static String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return null == value ? "" : value.toString();
    }
}
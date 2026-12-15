/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import bradley.pit.history.Json;
import bradley.pit.history.MutantStatus;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Appends one {@link MetricsEvent} as a single JSON line to an append-only file, then prunes it to
 * the retention window (contract P6.6, mutation series). {@code retention} is {@code "N"} (keep the
 * last N events), {@code "Nd"} (keep events from the last N days), or {@code null}/empty
 * (unbounded). Any other value is treated as unbounded.
 */
public final class MetricsAppender {

    private MetricsAppender() {
    }

    public static void append(Path file, MetricsEvent event, String retention) throws IOException {
        Files.writeString(file, serialize(event) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        SeriesPruner.applyRetention(file, retention);
    }

    private static String serialize(MetricsEvent event) {
        return "{\"timestamp\":" + Json.quote(event.getTimestamp())
                + ",\"commit\":" + (event.getCommit() == null ? "null" : Json.quote(event.getCommit()))
                + ",\"durationMs\":" + event.getDurationMs()
                + ",\"mutantTotal\":" + event.getMutantTotal()
                + ",\"score\":" + event.getScore()
                + ",\"statuses\":" + statusesJson(event.getStatuses())
                + "}";
    }

    /** One entry per status that occurred (count &gt; 0), in enum declaration order. */
    private static String statusesJson(Map<MutantStatus, Integer> statuses) {
        List<String> parts = new ArrayList<>();
        for (MutantStatus status : MutantStatus.values()) {
            Integer count = statuses.get(status);
            if (null != count && count > 0) {
                parts.add(Json.quote(status.name()) + ":" + count);
            }
        }
        return "{" + String.join(",", parts) + "}";
    }
}
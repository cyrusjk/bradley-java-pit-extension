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
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Appends one {@link MetricsEvent} as a single JSON line to an append-only file, then prunes it to
 * the retention window (contract P6.6). {@code retention} is {@code "N"} (keep the last N events),
 * {@code "Nd"} (keep events from the last N days), or {@code null}/empty (unbounded). Any other
 * value is treated as unbounded.
 */
public final class MetricsAppender {

    private MetricsAppender() {}

    public static void append(Path file, MetricsEvent event, String retention) throws IOException {
        Files.writeString(file, serialize(event) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (retention == null || retention.isEmpty()) {
            return;
        }
        if (retention.matches("\\d+")) {
            pruneCount(file, Integer.parseInt(retention));
        } else if (retention.matches("\\d+d")) {
            pruneDays(file, Integer.parseInt(retention.substring(0, retention.length() - 1)));
        }
    }

    private static String serialize(MetricsEvent event) {
        return "{\"timestamp\":" + Json.quote(event.timestamp())
                + ",\"commit\":" + (event.commit() == null ? "null" : Json.quote(event.commit()))
                + ",\"durationMs\":" + event.durationMs()
                + ",\"mutantTotal\":" + event.mutantTotal()
                + ",\"score\":" + event.score()
                + ",\"coverage\":" + event.coverage()
                + ",\"statuses\":" + statusesJson(event.statuses())
                + "}";
    }

    /** One entry per status that occurred (count &gt; 0), in enum declaration order. */
    private static String statusesJson(Map<MutantStatus, Integer> statuses) {
        List<String> parts = new ArrayList<>();
        for (MutantStatus status : MutantStatus.values()) {
            Integer count = statuses.get(status);
            if (count != null && count > 0) {
                parts.add(Json.quote(status.name()) + ":" + count);
            }
        }
        return "{" + String.join(",", parts) + "}";
    }

    private static void pruneCount(Path file, int n) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.size() <= n) {
            return;
        }
        rewrite(file, lines.subList(lines.size() - n, lines.size()));
    }

    private static void pruneDays(Path file, int n) throws IOException {
        Instant cutoff = Instant.now().minus(n, ChronoUnit.DAYS);
        List<String> kept = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> obj = (Map<String, Object>) Json.parse(line);
            String timestamp = (String) obj.get("timestamp");
            if (!Instant.parse(timestamp).isBefore(cutoff)) {
                kept.add(line);
            }
        }
        rewrite(file, kept);
    }

    /** Replaces the file with the given lines, each terminated by a newline (safe to append after). */
    private static void rewrite(Path file, List<String> lines) throws IOException {
        if (lines.isEmpty()) {
            Files.writeString(file, "", StandardCharsets.UTF_8);
            return;
        }
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }
}

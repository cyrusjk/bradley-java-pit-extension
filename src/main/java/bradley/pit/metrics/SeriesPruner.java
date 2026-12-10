/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import bradley.pit.history.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Shared JSONL retention pruning for the mutation and coverage series (contract P6.6). A retention
 * value of {@code "N"} keeps the last N lines, {@code "Nd"} keeps lines within the last N days, and
 * anything else (null, empty, unparseable) leaves the file unbounded.
 */
final class SeriesPruner {

    private SeriesPruner() {
    }

    static void applyRetention(Path file, String retention) throws IOException {
        if (retention == null || retention.isEmpty()) {
            return;
        }
        if (retention.matches("\\d+")) {
            pruneCount(file, Integer.parseInt(retention));
        } else if (retention.matches("\\d+d")) {
            pruneDays(file, Integer.parseInt(retention.substring(0, retention.length() - 1)));
        }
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

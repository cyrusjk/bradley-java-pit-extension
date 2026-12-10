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
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Shared JSONL retention pruning for the mutation and coverage series (contract P6.6). A retention
 * value of {@code "N"} keeps the last N runs (a run being one line in the mutation series, or a
 * group of lines sharing a timestamp in the coverage series), {@code "Nd"} keeps lines within the
 * last N days, and anything else (null, empty, unparseable) leaves the file unbounded.
 */
final class SeriesPruner {

    private SeriesPruner() {
    }

    static void applyRetention(Path file, String retention) throws IOException {
        if (retention == null || retention.isEmpty()) {
            return;
        }
        if (retention.matches("\\d+")) {
            pruneRuns(file, parseCount(retention));
        } else if (retention.matches("\\d+d")) {
            pruneDays(file, parseCount(retention.substring(0, retention.length() - 1)));
        }
    }

    /** The numeric part of a retention value, or {@code -1} when it overflows an {@code int}. */
    private static int parseCount(String digits) {
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException overRange) {
            return -1;
        }
    }

    /**
     * Keeps the last {@code n} runs. A run is a maximal group of consecutive lines sharing one
     * {@code timestamp}: the mutation series emits one line per run (so a run is one line), while
     * the coverage series emits one line per covered class and all of a run's lines share the run's
     * single timestamp (so a run is several lines). Lines are appended run-by-run, so a run's lines
     * are contiguous and the last {@code n} runs are the tail groups.
     */
    private static void pruneRuns(Path file, int n) throws IOException {
        if (n < 0) {
            return; // over int range: effectively unbounded, never a crash
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.isEmpty()) {
            return;
        }
        int keepFrom = lines.size();
        Set<String> runs = new LinkedHashSet<>();
        for (int i = lines.size() - 1; i >= 0; i--) {
            String timestamp = timestampOf(lines.get(i));
            runs.add(timestamp == null ? "?" + i : timestamp); // unparseable line is its own run
            if (runs.size() > n) {
                keepFrom = i + 1;
                break;
            }
        }
        if (keepFrom < lines.size()) {
            rewrite(file, lines.subList(keepFrom, lines.size()));
        }
    }

    /** The {@code timestamp} field of a series line, or {@code null} when the line is not a parseable
     * JSON object with a string timestamp. */
    private static String timestampOf(String line) {
        try {
            Object parsed = Json.parse(line);
            if (parsed instanceof Map) {
                Object timestamp = ((Map<?, ?>) parsed).get("timestamp");
                if (timestamp instanceof String) {
                    return (String) timestamp;
                }
            }
            return null;
        } catch (IllegalArgumentException malformed) {
            return null; // treated as its own run by the caller
        }
    }

    private static void pruneDays(Path file, int n) throws IOException {
        if (n < 0) {
            return; // over int range: effectively unbounded, never a crash
        }
        Instant cutoff = Instant.now().minus(n, ChronoUnit.DAYS);
        List<String> kept = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (isRecent(line, cutoff)) {
                kept.add(line);
            }
        }
        rewrite(file, kept);
    }

    /** True when {@code line} parses to a recent timestamp. A malformed line is dropped, never a crash. */
    private static boolean isRecent(String line, Instant cutoff) {
        try {
            Object parsed = Json.parse(line);
            if (!(parsed instanceof Map)) {
                return false;
            }
            Object timestamp = ((Map<?, ?>) parsed).get("timestamp");
            return timestamp instanceof String
                    && !Instant.parse((String) timestamp).isBefore(cutoff);
        } catch (IllegalArgumentException | DateTimeParseException malformed) {
            return false;
        }
    }

    /** Replaces the file with the given lines, each terminated by a newline. Written to a sibling temp
     * file and renamed over the target, so a crash never leaves a truncated series. */
    private static void rewrite(Path file, List<String> lines) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir == null) {
            dir = Path.of(".").toAbsolutePath();
        }
        Path fileName = file.getFileName();
        Path temp = Files.createTempFile(dir, fileName == null ? "series" : fileName.toString(), ".tmp");
        try {
            Files.writeString(temp, lines.isEmpty() ? "" : String.join("\n", lines) + "\n",
                    StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

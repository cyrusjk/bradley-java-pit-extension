/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Retention pruning for the mutation and coverage series (contract P6.6). The count form ("N")
 * keeps the last N <em>runs</em>, not the last N lines: a run is a maximal group of consecutive
 * lines sharing one {@code timestamp}, so the mutation series (one line per run) and the coverage
 * series (one line per covered class, all sharing the run's single timestamp) prune to the same
 * unit.
 */
class SeriesPrunerTest {

    @TempDir
    Path tempDir;

    private static String line(String timestamp) {
        return "{\"timestamp\":\"" + timestamp + "\",\"className\":\"C\"}";
    }

    @Test
    void countRetentionKeepsTheLastNRunsNotNLines() throws IOException {
        // spec: P6.6#O10 — a run is a group of class-lines sharing one timestamp; retention "N"
        // keeps the last N runs (every line of them), not the last N lines. Three runs of 2, 2, 1
        // lines: keeping 2 runs keeps the last 3 lines, where the old per-line prune kept only 2.
        Path file = tempDir.resolve("coverage.jsonl");
        write(file, List.of(line("t1"), line("t1"), line("t2"), line("t2"), line("t3")));

        SeriesPruner.applyRetention(file, "2");

        assertEquals(List.of(line("t2"), line("t2"), line("t3")), Files.readAllLines(file),
                "keeps the last 2 runs (3 lines), not the last 2 lines");
    }

    @Test
    void countRetentionBeyondTheNumberOfRunsKeepsEverything() throws IOException {
        // spec: P6.6#O10 — when there are fewer runs than N, every line is kept; the prune is a
        // no-op, never a truncation to N lines.
        Path file = tempDir.resolve("few.jsonl");
        write(file, List.of(line("t1"), line("t1"), line("t2")));

        SeriesPruner.applyRetention(file, "5");

        assertEquals(List.of(line("t1"), line("t1"), line("t2")), Files.readAllLines(file),
                "fewer runs than N keeps every line");
    }

    @Test
    void aMalformedLineIsItsOwnRunAndIsKeptWhenRecent() throws IOException {
        // spec: P6.6 failure behaviour — a line that cannot be parsed never crashes the count prune;
        // treated as its own single-line run, it is still kept when it is among the last N runs.
        Path file = tempDir.resolve("malformed.jsonl");
        write(file, List.of(line("t1"), "{not json", line("t2")));

        SeriesPruner.applyRetention(file, "2");

        assertEquals(List.of("{not json", line("t2")), Files.readAllLines(file),
                "the malformed line and the last run are the 2 most recent runs");
    }

    private static void write(Path file, List<String> lines) {
        try {
            Files.writeString(file, lines.isEmpty() ? "" : String.join("\n", lines) + "\n");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}

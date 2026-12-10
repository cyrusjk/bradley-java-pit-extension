/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.pit.history.Json;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the P6.6 coverage appender: one JSON line per covered class, appended and pruned by the
 * same retention grammar as the mutation series. Assertions parse each line with {@link Json#parse}.
 */
class CoverageAppenderTest {

    @TempDir
    Path tempDir;

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parse(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static int integer(Object o) {
        return ((Number) o).intValue();
    }

    private static List<String> lines(Path file) throws IOException {
        return Files.readAllLines(file);
    }

    @Test
    void oneCoveredClassAppendsOneLineWithTheContractFields() throws IOException {
        // spec: P6.6#O8 — one JSON line per covered class, carrying that class's raw line counts.
        Path file = tempDir.resolve("coverage.jsonl");
        CoverageAppender.append(file,
                CoverageEvent.of("2026-12-10T14:03:22Z", "abc123", "stake.Staked", 10, 25), null);

        List<String> ls = lines(file);
        assertEquals(1, ls.size(), "one covered class appends exactly one line");
        Map<String, Object> line = parse(ls.get(0));
        assertEquals("2026-12-10T14:03:22Z", line.get("timestamp"));
        assertEquals("abc123", line.get("commit"));
        assertEquals("stake.Staked", line.get("className"));
        assertEquals(10, integer(line.get("coveredLines")));
        assertEquals(25, integer(line.get("totalLines")));
    }

    @Test
    void threeAppendsLeaveThreeLinesNoneDropped() throws IOException {
        // spec: P6.6#O8 — every emitted event is received: N appends leave N lines, none silently
        // dropped, in append order.
        Path file = tempDir.resolve("coverage.jsonl");
        CoverageAppender.append(file,
                CoverageEvent.of("2026-12-10T14:03:22Z", "a", "stake.Staked", 10, 25), null);
        CoverageAppender.append(file,
                CoverageEvent.of("2026-12-10T14:03:22Z", "b", "stake.Ledger", 1, 5), null);
        CoverageAppender.append(file,
                CoverageEvent.of("2026-12-10T14:03:22Z", "c", "stake.Other", 3, 9), null);

        List<String> ls = lines(file);
        assertEquals(3, ls.size(), "three appends leave three lines, none dropped");
        assertEquals("stake.Staked", parse(ls.get(0)).get("className"));
        assertEquals("stake.Ledger", parse(ls.get(1)).get("className"));
        assertEquals("stake.Other", parse(ls.get(2)).get("className"));
    }

    @Test
    void countRetentionPrunesToTheMostRecentN() throws IOException {
        // spec: P6.6#O10 — retention "N" prunes the coverage file to the most recent N lines.
        Path file = tempDir.resolve("coverage.jsonl");
        for (int i = 0; i < 3; i++) {
            CoverageAppender.append(file,
                    CoverageEvent.of("2026-12-10T14:0" + i + ":00Z", "c" + i, "stake.Staked", i, 25),
                    "2");
        }

        List<String> ls = lines(file);
        assertEquals(2, ls.size(), "retention \"2\" leaves exactly two lines");
        assertEquals("c1", parse(ls.get(0)).get("commit"), "the survivor is the second-newest");
        assertEquals("c2", parse(ls.get(1)).get("commit"));
    }

    @Test
    void dayRetentionRemovesEventsOlderThanNDays() throws IOException {
        // spec: P6.6#O10 — retention "Nd" removes coverage events older than N days and keeps the
        // newer ones, the same grammar as the mutation series.
        Path file = tempDir.resolve("coverage.jsonl");
        String now = Instant.now().toString();
        String old = Instant.now().minus(4, ChronoUnit.DAYS).toString();
        CoverageAppender.append(file,
                CoverageEvent.of(now, "fresh", "stake.Staked", 10, 25), "1d");
        CoverageAppender.append(file,
                CoverageEvent.of(old, "stale", "stake.Ledger", 1, 5), "1d");

        List<String> ls = lines(file);
        assertEquals(1, ls.size(), "the 4-day-old event is pruned, the fresh one kept");
        assertEquals(now, parse(ls.get(0)).get("timestamp"));
    }

    @Test
    void nullCommitIsWrittenAsJsonNull() throws IOException {
        // spec: P6.6#O12 — when git is unavailable the commit is null, and the line still succeeds.
        Path file = tempDir.resolve("coverage.jsonl");
        CoverageAppender.append(file,
                CoverageEvent.of("2026-12-10T14:03:22Z", null, "stake.Staked", 10, 25), null);

        assertEquals(null, parse(lines(file).get(0)).get("commit"), "commit is JSON null");
    }
}

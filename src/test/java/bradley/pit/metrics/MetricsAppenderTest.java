/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import bradley.pit.history.Json;
import bradley.pit.history.MutantStatus;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for the P6.6 metrics-appender contract, derived from
 * {@code docs/contracts/P6.6.md} and the S1 skeleton's public API only. Every test is red with
 * {@link UnsupportedOperationException} (from {@link MetricsEvent#of} or {@link MetricsAppender#append})
 * until S5 lands. Assertions parse each appended line with {@link Json#parse} and read the
 * contract's field names.
 */
class MetricsAppenderTest {

    @TempDir
    Path tempDir;

    private static MetricsEvent event(String timestamp, String commit, long durationMs,
            double score, Map<MutantStatus, Integer> statuses) {
        return MetricsEvent.of(timestamp, commit, durationMs, score, statuses);
    }

    private static MetricsEvent event(String timestamp, String commit, int killed, int survived) {
        Map<MutantStatus, Integer> statuses = new LinkedHashMap<>();
        if (killed > 0) {
            statuses.put(MutantStatus.KILLED, killed);
        }
        if (survived > 0) {
            statuses.put(MutantStatus.SURVIVED, survived);
        }
        int total = killed + survived;
        double score = total == 0 ? 0.0 : (double) killed / total;
        return event(timestamp, commit, 100L, score, statuses);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parse(String json) {
        return (Map<String, Object>) Json.parse(json);
    }

    private static int integer(Object o) {
        return ((Number) o).intValue();
    }

    private static double decimal(Object o) {
        return ((Number) o).doubleValue();
    }

    private static List<String> lines(Path file) throws IOException {
        return Files.readAllLines(file);
    }

    // ---------------------------------------------------------------- I1

    @Test
    void oneRunAppendsExactlyOneLine() throws IOException {
        // spec: P6.6#I1 — one run appends exactly one JSON line, never a partial or duplicated one.
        Path file = tempDir.resolve("metrics.jsonl");
        MetricsAppender.append(file, event(Instant.now().toString(), "abc", 1, 1), null);

        List<String> lines = lines(file);
        assertEquals(1, lines.size(), "one append writes exactly one line");
        parse(lines.get(0)); // must be a single valid JSON object, not trailing data
    }

    // ---------------------------------------------------------------- O1

    @Test
    void twoRunsAppendTwoLines() throws IOException {
        // spec: P6.6#O1 — the file is append-only: a second run adds a second line rather than
        // overwriting the first.
        Path file = tempDir.resolve("metrics.jsonl");
        MetricsAppender.append(file, event("2026-12-10T14:00:00Z", "abc", 1, 1), null);
        MetricsAppender.append(file, event("2026-12-10T14:01:00Z", "def", 2, 0), null);

        List<String> lines = lines(file);
        assertEquals(2, lines.size(), "two appends leave two lines, not one (overwrite)");
        assertEquals("2026-12-10T14:00:00Z", parse(lines.get(0)).get("timestamp"));
        assertEquals("2026-12-10T14:01:00Z", parse(lines.get(1)).get("timestamp"));
    }

    // ---------------------------------------------------------------- O2

    @Test
    @SuppressWarnings("unchecked")
    void scoreFieldRecordsTheGivenScoreAndStatusCounts() throws IOException {
        // spec: P6.6#O2 — the line's "score" is the score the event carried, and its
        // statuses.KILLED/SURVIVED match the run's counts. (killed/(killed+survived) is computed by
        // the listener wiring; at this seam we assert the value is written verbatim.) The fixture
        // uses 2 killed vs 1 survived so the ratio is neither 0 nor 1.
        Path file = tempDir.resolve("metrics.jsonl");
        MetricsAppender.append(file, event("2026-12-10T14:03:22Z", "abc", 2, 1), null);

        Map<String, Object> line = parse(lines(file).get(0));
        assertEquals(2.0 / 3.0, decimal(line.get("score")), 1e-9);
        Map<String, Object> statuses = (Map<String, Object>) line.get("statuses");
        assertEquals(2, integer(statuses.get("KILLED")));
        assertEquals(1, integer(statuses.get("SURVIVED")));
    }

    // ---------------------------------------------------------------- O3

    @Test
    void countRetentionKeepsTheMostRecentNEvents() throws IOException {
        // spec: P6.6#O3 — retention "N" prunes to the most recent N lines, not the first N.
        Path file = tempDir.resolve("metrics.jsonl");
        MetricsAppender.append(file, event("2026-12-10T14:00:00Z", "oldest", 1, 1), "2");
        MetricsAppender.append(file, event("2026-12-10T14:01:00Z", "middle", 1, 1), "2");
        MetricsAppender.append(file, event("2026-12-10T14:02:00Z", "newest", 1, 1), "2");

        List<String> lines = lines(file);
        assertEquals(2, lines.size(), "retention \"2\" leaves exactly two lines");
        assertEquals("middle", parse(lines.get(0)).get("commit"),
                "the survivor is the second-newest, not the oldest");
        assertEquals("newest", parse(lines.get(1)).get("commit"));
    }

    // ---------------------------------------------------------------- O4

    @Test
    void dayRetentionRemovesEventsOlderThanNDays() throws IOException {
        // spec: P6.6#O4 — retention "Nd" removes events older than N days and keeps the newer ones.
        Path file = tempDir.resolve("metrics.jsonl");
        String now = Instant.now().toString();
        String old = Instant.now().minus(4, ChronoUnit.DAYS).toString();
        MetricsAppender.append(file, event(now, "fresh", 1, 1), "1d");
        MetricsAppender.append(file, event(old, "stale", 1, 1), "1d");

        List<String> lines = lines(file);
        assertEquals(1, lines.size(), "the 4-day-old event is pruned, the fresh one kept");
        assertEquals(now, parse(lines.get(0)).get("timestamp"));
    }

    @Test
    void dayRetentionDropsAMalformedLineInsteadOfCrashing() throws IOException {
        // spec: P6.6 — failure behaviour: a malformed pre-existing line is dropped during a
        // day-prune, never a crash that wedges the series.
        Path file = tempDir.resolve("metrics.jsonl");
        Files.writeString(file, "not valid json\n");
        String now = Instant.now().toString();
        MetricsAppender.append(file, event(now, "fresh", 1, 1), "1d");

        List<String> lines = lines(file);
        assertEquals(1, lines.size(), "the malformed line is dropped, the fresh event kept");
        assertEquals(now, parse(lines.get(0)).get("timestamp"));
    }

    // ---------------------------------------------------------------- I2

    @Test
    @SuppressWarnings("unchecked")
    void lineIsOneValidJsonObjectWithTheContractFields() throws IOException {
        // spec: P6.6#I2 — the line is a single JSON object carrying the same mutantTotal and statuses
        // values the event holds, under the contract's field names, with zero-count statuses omitted.
        Map<MutantStatus, Integer> statuses = new LinkedHashMap<>();
        statuses.put(MutantStatus.KILLED, 2);
        statuses.put(MutantStatus.SURVIVED, 1);
        statuses.put(MutantStatus.NO_COVERAGE, 0);
        MetricsEvent event = event("2026-12-10T14:03:22Z", "abc123", 150L, 2.0 / 3.0, statuses);

        Path file = tempDir.resolve("metrics.jsonl");
        MetricsAppender.append(file, event, null);

        Map<String, Object> line = parse(lines(file).get(0));
        assertEquals("2026-12-10T14:03:22Z", line.get("timestamp"));
        assertEquals("abc123", line.get("commit"));
        assertEquals(150, integer(line.get("durationMs")));
        assertEquals(3, integer(line.get("mutantTotal")));
        assertEquals(2.0 / 3.0, decimal(line.get("score")), 1e-9);

        Map<String, Object> statusesJson = (Map<String, Object>) line.get("statuses");
        assertEquals(2, integer(statusesJson.get("KILLED")));
        assertEquals(1, integer(statusesJson.get("SURVIVED")));
        assertFalse(statusesJson.containsKey("NO_COVERAGE"),
                "a status that did not occur (count 0) is omitted from the statuses object");
    }

    // ---------------------------------------------------------------- O5

    @Test
    void nullCommitIsWrittenAsJsonNull() throws IOException {
        // spec: P6.6#O5 — when git is unavailable the commit is null, and the line still succeeds;
        // the JSON carries "commit": null.
        Path file = tempDir.resolve("metrics.jsonl");
        Map<MutantStatus, Integer> statuses = new LinkedHashMap<>();
        statuses.put(MutantStatus.SURVIVED, 1);
        MetricsAppender.append(file,
                event("2026-12-10T14:03:22Z", null, 100L, 0.0, statuses), null);

        Map<String, Object> line = parse(lines(file).get(0));
        assertEquals(null, line.get("commit"), "commit is JSON null when git is unavailable");
    }

    // ------------------------------------------------- failure behaviour

    @Test
    void nullAndEmptyRetentionLeaveTheFileUnbounded() throws IOException {
        // spec: P6.6 — failure behaviour: absent/empty retention means unbounded growth, so three
        // appends leave three lines under both null and "" retention.
        Path nullFile = tempDir.resolve("null.jsonl");
        Path emptyFile = tempDir.resolve("empty.jsonl");
        for (int i = 0; i < 3; i++) {
            MetricsAppender.append(nullFile, event("2026-12-10T14:0" + i + ":00Z", "c" + i, 1, 1), null);
            MetricsAppender.append(emptyFile, event("2026-12-10T14:0" + i + ":00Z", "c" + i, 1, 1), "");
        }

        assertEquals(3, lines(nullFile).size(), "null retention never prunes");
        assertEquals(3, lines(emptyFile).size(), "empty retention never prunes");
    }

    @Test
    void overRangeRetentionIsTreatedAsUnbounded() throws IOException {
        // spec: P6.6 — failure behaviour: an over-range retention value ("9999999999") is treated
        // as no retention (unbounded), never a crash.
        Path file = tempDir.resolve("over.jsonl");
        MetricsAppender.append(file, event("2026-12-10T14:00:00Z", "c0", 1, 1), "9999999999");
        MetricsAppender.append(file, event("2026-12-10T14:01:00Z", "c1", 1, 1), "9999999999");

        assertEquals(2, lines(file).size(), "over-range retention leaves the file unbounded, no crash");
    }
}

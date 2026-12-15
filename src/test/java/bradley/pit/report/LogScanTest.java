/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** LogScan reads the delta log's per-run header facts and counts, skipping whitespace lines. */
class LogScanTest {

    @Test
    void readsEachRunsHeaderAndCounts(@TempDir Path dir) throws IOException {
        // spec: R5 — LogScan reads each run's header facts and per-run transition counts
        Path log = dir.resolve("history.jsonl");
        Files.writeString(log, String.join("\n",
                "{\"run\":\"run-1\",\"configHash\":\"cfg-a\",\"timestamp\":\"t-1\"}",
                "{\"from\":\"KILLED\",\"to\":\"SURVIVED\",\"m\":{},\"test\":null,\"l\":\"NORMAL\",\"ack\":false}",
                "{\"from\":\"SURVIVED\",\"to\":\"KILLED\",\"m\":{},\"test\":\"t\",\"l\":\"NORMAL\",\"ack\":false}",
                "{\"new\":{\"m\":{},\"status\":\"SURVIVED\",\"test\":null,\"l\":\"NORMAL\",\"ack\":false}}",
                "{\"removed\":{\"m\":{},\"status\":\"KILLED\",\"test\":\"t\",\"l\":\"NORMAL\",\"ack\":false}}",
                "{\"run\":\"run-2\",\"configHash\":\"cfg-b\",\"timestamp\":\"t-2\"}") + "\n");

        LogScan scan = LogScan.load(log);
        assertNotNull(scan);
        List<LogScan.Run> runs = scan.getRuns();
        assertEquals(2, runs.size());
        assertEquals("cfg-a", runs.get(0).getConfigHash());
        assertEquals("t-1", runs.get(0).getTimestamp());
        assertEquals(2, runs.get(0).getVerdictChanges());
        assertEquals(1, runs.get(0).getFixed());
        assertEquals(1, runs.get(0).getAdded());
        assertEquals(1, runs.get(0).getRemoved());
        assertEquals("cfg-b", runs.get(1).getConfigHash());
        assertEquals("t-2", runs.get(1).getTimestamp());
        assertEquals(0, runs.get(1).getVerdictChanges());
        assertEquals(0, runs.get(1).getFixed());
        assertEquals(0, runs.get(1).getAdded());
        assertEquals(0, runs.get(1).getRemoved());
    }

    @Test
    void skipsWhitespaceOnlyLines(@TempDir Path dir) throws IOException {
        // spec: R5 — whitespace-only log lines are skipped, not malformed records
        Path log = dir.resolve("history.jsonl");
        Files.writeString(log,
                "   \n{\"run\":\"run-1\",\"configHash\":\"cfg-a\",\"timestamp\":\"t-1\"}\n\t\n");

        LogScan scan = LogScan.load(log);
        assertNotNull(scan, "a whitespace-only line is not a malformed record");
        assertEquals(1, scan.getRuns().size());
        assertEquals("cfg-a", scan.getRuns().get(0).getConfigHash());
    }

    @Test
    void readSeriesSkipsWhitespaceOnlyLines(@TempDir Path dir) throws IOException {
        // spec: R5 — whitespace-only coverage-series lines are skipped
        Path series = dir.resolve("coverage.jsonl");
        Files.writeString(series,
                "   \n"
                + "{\"timestamp\":\"t-1\",\"className\":\"com.example.A\",\"coveredLines\":1,\"totalLines\":2}\n");

        var parsed = DeltasTab.readSeries(series.toString());
        assertEquals(1, parsed.size());
        assertEquals(1, parsed.get("t-1").get("com.example.A")[0]);
        assertEquals(2, parsed.get("t-1").get("com.example.A")[1]);
    }
}

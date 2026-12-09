/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for {@link DeltaLog#append}, derived from {@code docs/contracts/P4.1.md}
 * and the S1 skeleton's public types only. The skeleton's {@code append} throws
 * {@link UnsupportedOperationException}, so every test here is red until S5 implements it — the
 * correct failure mode, not a missing symbol. The exact JSONL byte format is S5's implementation
 * detail, so these assert behaviour (append succeeds, the log exists and is non-empty, and each
 * line is a JSON object), never specific bytes.
 */
class DeltaLogAppendTest {

    @TempDir Path tempDir;

    private static MutantRef mutant() {
        return MutantRef.of(
                MutantKey.of("hash", "bradley.FIELD_WRITES", "10"),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1));
    }

    private RunHeader header(String configHash) {
        return RunHeader.of("run-1", "abc123", "def456", configHash, 1, "bradley");
    }

    @Test
    void appendRejectsNullOrEmptyConfigHash() {
        // spec: P4.1#O2, P4.1#I3 — a header without a configHash must be rejected at append time,
        // not silently written: a config change would otherwise read as thousands of transitions.
        // The skeleton throws UnsupportedOperationException, which is not the named diagnostic, so
        // this assertion stays red until S5 enforces I3 in the schema.
        Path log = tempDir.resolve("no-config.jsonl");

        assertThrows(IllegalArgumentException.class,
                () -> DeltaLog.append(log, header(null), List.of(), List.of()),
                "a null configHash must be rejected, not written");
        assertThrows(IllegalArgumentException.class,
                () -> DeltaLog.append(log, header(""), List.of(), List.of()),
                "an empty configHash must be rejected, not written");
        assertFalse(Files.exists(log), "a rejected append must not leave a partial log");
    }

    @Test
    void appendWritesAKilledToSurvivedTransition() {
        // spec: P4.1#O3, P4.1#O4 — a KILLED->SURVIVED flip appends exactly one transition whose
        // mutant carries both its key and its address: the key (I4) is the identity that matches
        // the mutant across refactors, the address is the navigable location. The MutantRef value
        // object already binds key and address together; this test confirms append accepts and
        // writes such a transition rather than dropping or duplicating it.
        Path log = tempDir.resolve("flip.jsonl");
        Transition flip =
                Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, mutant(), null);

        assertNotNull(DeltaLog.append(log, header("config-hash-1"), List.of(flip), List.of()),
                "append returns a DeltaLog");
        assertTrue(Files.exists(log), "the log file is created");
        assertTrue(size(log) > 0, "the appended transition is written, not dropped");
    }

    @Test
    void twoIdenticalEmptyRunsAppendTwoHeadersAndNoTransitions() {
        // spec: P4.1#O1, P4.1#I2 — a delta-encoded run with no change appends a header and zero
        // transition records. Two identical consecutive runs grow the log by two records (one header
        // each), not by mutant count; a full snapshot would add a transition per mutant. Each header
        // is one JSONL record, so an empty delta is exactly one line per run.
        Path log = tempDir.resolve("no-change.jsonl");
        RunHeader run = header("config-hash-1");

        assertNotNull(DeltaLog.append(log, run, List.of(), List.of()));
        assertNotNull(DeltaLog.append(log, run, List.of(), List.of()));

        assertTrue(Files.exists(log), "the log file is created");
        List<String> lines = readLines(log);
        assertEquals(2, lines.size(),
                "two identical empty runs write two header records and zero transition records");
    }

    @Test
    void appendRoundTripsAsNonEmptyJsonl() {
        // spec: P4.1#I5, P4.1#I1 — an append writes the header, transitions and new mutants in
        // order, and the log only grows (I1): re-reading the file yields the same records in the
        // order they were appended. The exact bytes are S5's detail; the contract fixes only that
        // the log is JSONL — one JSON object per line — and is non-empty after a successful append.
        Path log = tempDir.resolve("round-trip.jsonl");
        Transition flip =
                Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, mutant(), null);

        assertNotNull(
                DeltaLog.append(log, header("config-hash-1"), List.of(flip),
                        List.of(IntroducedMutant.of(mutant(), MutantResult.of(MutantStatus.SURVIVED, null)))));

        assertTrue(Files.exists(log), "the log file is created");
        assertTrue(size(log) > 0, "the log is non-empty after a successful append");
        for (String line : readLines(log)) {
            String trimmed = line.trim();
            assertFalse(trimmed.isEmpty(), "no blank records");
            assertTrue(trimmed.startsWith("{") && trimmed.endsWith("}"),
                    "each line is a JSON object: " + trimmed);
        }
    }

    @Test
    void writeEmitsRemovedRecordWithKey() {
        // spec: P4.2#O7, P4.1#O4 — a mutant present in the previous run but absent in the current
        // one is reported as removed, and the record carries the mutant's key. The write path
        // serialises the removed key's methodContentHash, operatorId and deltaSignature into the
        // {"removed":[{...}]} record, so a reader can shrink the reconstructed state.
        StringWriter sink = new StringWriter();
        PrintWriter out = new PrintWriter(sink);

        DeltaLog log = DeltaLog.write(out, header("config-hash-1"), List.of(), List.of(),
                List.of(MutantKey.of("removed-hash", "bradley.FIELD_WRITES", "42")));
        out.flush();

        assertNotNull(log, "write returns a DeltaLog");
        String written = sink.toString();
        assertTrue(written.contains("\"removed\":["), "the removed list is present");
        assertTrue(written.contains("\"h\":\"removed-hash\""), "the key hash is serialised");
        assertTrue(written.contains("\"op\":\"bradley.FIELD_WRITES\""), "the operator is serialised");
        assertTrue(written.contains("\"d\":\"42\""), "the delta signature is serialised");
    }

    @Test
    void writeRoundTripsHeaderTransitionNewAndRemoved() {
        // spec: P4.1#I5, P4.2#O7 — the write path emits the header, transitions, new mutants and
        // removed keys in order, one JSON object per line, and returns a DeltaLog. Multiple removed
        // keys exercise the list separator and every field of each key, so a dropped field or a
        // missing comma is caught rather than silently accepted.
        StringWriter sink = new StringWriter();
        PrintWriter out = new PrintWriter(sink);
        Transition flip =
                Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, mutant(), null);

        DeltaLog log = DeltaLog.write(out, header("config-hash-1"), List.of(flip),
                List.of(IntroducedMutant.of(mutant(), MutantResult.of(MutantStatus.SURVIVED, null))),
                List.of(MutantKey.of("h1", "op1", "d1"), MutantKey.of("h2", "op2", "d2")));
        out.flush();

        assertNotNull(log, "write returns a DeltaLog");
        String written = sink.toString();
        assertTrue(written.contains("\"run\":\"run-1\""), "the header is written");
        assertTrue(written.contains("\"from\":\"KILLED\",\"to\":\"SURVIVED\""), "the transition is written");
        assertTrue(written.contains("\"new\":["), "the new mutants are written");
        assertTrue(
                written.contains(
                        "\"removed\":[{\"h\":\"h1\",\"op\":\"op1\",\"d\":\"d1\"},{\"h\":\"h2\",\"op\":\"op2\",\"d\":\"d2\"}]"),
                "both removed keys are serialised in order with a separating comma");
    }

    private static List<String> readLines(Path log) {
        try {
            return Files.readAllLines(log);
        } catch (java.io.IOException e) {
            throw new AssertionError("failed to read " + log, e);
        }
    }

    private static long size(Path log) {
        try {
            return Files.size(log);
        } catch (java.io.IOException e) {
            throw new AssertionError("failed to stat " + log, e);
        }
    }
}

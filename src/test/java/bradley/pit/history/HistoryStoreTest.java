/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.StringReader;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for the P4.3 {@link HistoryStore} reconstruction surface, derived from
 * {@code docs/contracts/P4.3.md} and the S1 skeleton's public types only. Every test here reaches
 * {@link HistoryStore#load}, which the skeleton stubs with {@link UnsupportedOperationException},
 * so the whole class is red until S5 lands — the correct failure mode, not a missing symbol. Each
 * test names the contract row it encodes — {@code P4.3#O<n>} or {@code P4.3#I<n>} — in its
 * {@code spec:} line.
 *
 * <p>The fixture logs are authored with the already-implemented {@link DeltaLog#append} (the
 * de-facto wire format from P4.1), never hand-written bytes, so these tests do not guess at the
 * encoding. The one thing the current writer does <em>not</em> record is a new mutant's initial
 * status — see the {@code spec:} note on {@link #snapshotReproducesFullStateAtEachRun} — which is a
 * wire-format gap that a lossless loader must close.
 */
class HistoryStoreTest {

    @TempDir Path tempDir;

    private static final String CONFIG_A = "config-hash-A";

    private static MutantKey key(String signature) {
        return MutantKey.of("hash", "bradley.FIELD_WRITES", signature);
    }

    private static MutantRef ref(String signature) {
        return MutantRef.of(
                key(signature),
                MutantAddress.of("com.example.Foo", "run", "()I", 42, "bradley.FIELD_WRITES", 1));
    }

    private static IntroducedMutant nm(String signature, MutantStatus status, String killingTest) {
        return IntroducedMutant.of(ref(signature), MutantResult.of(status, killingTest));
    }

    private static RunHeader header(String runId, String commit, String base) {
        return RunHeader.of(runId, commit, base, CONFIG_A, 1, "bradley");
    }

    @Test
    void snapshotReproducesFullStateAtEachRun() {
        // spec: P4.3#O1, P4.3#I1 — the loader reconstructs the full mutant->result map at every
        // run by replaying the deltas from the base; snapshot(i) reproduces exactly the state
        // compute() was given for run i, never a re-derived approximation. Three runs, one mutant
        // flipped KILLED->SURVIVED then another SURVIVED->KILLED, must replay to the recorded maps.
        //
        // WIRE-FORMAT GAP: the baseline {"new":[...]} record carries key + address but no status
        // and no killing test, so run 0's ground-truth map below (m1=SURVIVED, m2=KILLED by T0)
        // is not recoverable from the log alone. A lossless loader (I1) must persist a new
        // mutant's initial status — the current writer does not. This assertion is the concrete
        // proof of that requirement.
        Path log = tempDir.resolve("three-runs.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null), nm("2", MutantStatus.KILLED, "T0")));
        DeltaLog.append(
                log,
                header("run-2", "c2", "c1"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("2"), null)),
                List.of());
        DeltaLog.append(
                log,
                header("run-3", "c3", "c2"),
                List.of(Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED, ref("1"), "T1")),
                List.of());

        Map<MutantKey, MutantResult> run0 =
                Map.of(
                        key("1"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("2"), MutantResult.of(MutantStatus.KILLED, "T0"));
        Map<MutantKey, MutantResult> run1 =
                Map.of(
                        key("1"), MutantResult.of(MutantStatus.SURVIVED, null),
                        key("2"), MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantResult> run2 =
                Map.of(
                        key("1"), MutantResult.of(MutantStatus.KILLED, "T1"),
                        key("2"), MutantResult.of(MutantStatus.SURVIVED, null));

        HistoryStore store = HistoryStore.load(log);

        assertEquals(3, store.runs().size(), "three runs, one header each");
        assertEquals(run0, store.snapshot(0).results(), "snapshot(0) is the base state");
        assertEquals(run1, store.snapshot(1).results(), "snapshot(1) replays the KILLED->SURVIVED flip");
        assertEquals(run2, store.snapshot(2).results(), "snapshot(2) replays the SURVIVED->KILLED flip");
    }

    @Test
    void runsReturnsHeadersInAppendOrder() {
        // spec: P4.3#O1, P4.1#I5 — runs() returns the run headers in the order they were appended;
        // each run's base is the previous run's commit, so the sequence is reconstructible and
        // ordered. Order, not any hash/iteration order, is what a trend query depends on.
        Path log = tempDir.resolve("ordered.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null)));
        DeltaLog.append(log, header("run-2", "c2", "c1"), List.of(), List.of());

        HistoryStore store = HistoryStore.load(log);

        assertEquals(
                List.of(header("run-1", "c1", "c0"), header("run-2", "c2", "c1")),
                store.runs(),
                "headers are returned in append order");
    }

    @Test
    void scoreIsKilledOverKilledPlusSurvived() {
        // spec: P4.3#RunSnapshot.score, P4.2#Score — a snapshot's score is KILLED / (KILLED +
        // SURVIVED), excluding the broken statuses and NO_COVERAGE. The run-3 state has one KILLED
        // and one SURVIVED mutant, so the score is 0.5. Score is only reachable through a loaded
        // snapshot (the constructor is package-private), so this is red until load() lands.
        Path log = tempDir.resolve("score.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.KILLED, "T"), nm("2", MutantStatus.KILLED, "T")));
        DeltaLog.append(
                log,
                header("run-2", "c2", "c1"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("2"), null)),
                List.of());

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(1);

        assertEquals(0.5, snapshot.score(), 0.0, "one KILLED of two scorable mutants");
    }

    @Test
    void loadIsDeterministicAcrossCalls() {
        // spec: P4.3#I3 — the same log yields the same analyses across runs and machines; no query
        // depends on map/hash iteration order. Loading twice and reading a snapshot must give equal
        // results every time.
        Path log = tempDir.resolve("deterministic.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null)));

        HistoryStore first = HistoryStore.load(log);
        HistoryStore second = HistoryStore.load(log);

        assertEquals(first.runs(), second.runs(), "runs() is stable across loads");
        assertEquals(
                first.snapshot(0).results(),
                second.snapshot(0).results(),
                "snapshot(0) is stable across loads");
    }

    @Test
    void loadFromReaderMatchesLoadFromPath() throws java.io.IOException {
        // spec: P4.3#I3 — loading from a stream yields the same store as loading from a path for
        // the same bytes. The reuse engine reads the SPI's Reader, so the two entry points must
        // agree, or reuse would key against a different snapshot than the file actually holds.
        Path log = tempDir.resolve("reader.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null)));

        HistoryStore fromPath = HistoryStore.load(log);
        HistoryStore fromReader = HistoryStore.load(new StringReader(java.nio.file.Files.readString(log)));

        assertEquals(fromPath.runs(), fromReader.runs(), "same headers from both entry points");
        assertEquals(
                fromPath.snapshot(0).results(),
                fromReader.snapshot(0).results(),
                "same snapshot from both entry points");
    }

    @Test
    void loadToleratesWhitespaceOnlyLines() throws java.io.IOException {
        // spec: P4.1#I2 — a whitespace-only line between records is ignored, so a hand-edited log
        // with trailing blank lines still parses; the loader trims a line before deciding it is
        // empty, or the whitespace would be handed to the JSON parser and fail the whole load.
        Path log = tempDir.resolve("whitespace.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null)));
        java.nio.file.Files.writeString(log, "   \n", java.nio.file.StandardOpenOption.APPEND);

        HistoryStore store = HistoryStore.load(log);

        assertEquals(1, store.runs().size(), "the whitespace-only line is skipped, not parsed");
    }
}

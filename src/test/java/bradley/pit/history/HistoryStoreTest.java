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

import bradley.annotations.StakeLevel;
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
 * {@code docs/history/contracts/P4.3.md} and the S1 skeleton's public types only. Every test here reaches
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

    private static IntroducedMutant nm(String signature, MutantStatus status, String killingTest,
            StakeLevel level) {
        return IntroducedMutant.of(ref(signature), MutantResult.of(status, killingTest, level));
    }

    private static IntroducedMutant nm(String signature, MutantStatus status, String killingTest,
            StakeLevel level, boolean acknowledged) {
        return IntroducedMutant.of(
                ref(signature), MutantResult.of(status, killingTest, level, acknowledged));
    }

    private static RunHeader header(String runId, String commit, String base) {
        return RunHeader.of(runId, commit, base, CONFIG_A, 1, "bradley", 150L, "2026-12-10T14:03:22Z");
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

        assertEquals(3, store.getRuns().size(), "three runs, one header each");
        assertEquals(run0, store.snapshot(0).getResults(), "snapshot(0) is the base state");
        assertEquals(run1, store.snapshot(1).getResults(), "snapshot(1) replays the KILLED->SURVIVED flip");
        assertEquals(run2, store.snapshot(2).getResults(), "snapshot(2) replays the SURVIVED->KILLED flip");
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
                store.getRuns(),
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

        assertEquals(0.5, snapshot.getScore(), 0.0, "one KILLED of two scorable mutants");
    }

    @Test
    void scoreExcludesIgnorableFindings() {
        // spec: P7.1#O8, P4.3#RunSnapshot.score — an IGNORABLE finding is excluded from the main
        // score, so one KILLED and one IGNORABLE survivor score 1.0, not 0.5. The level survives the
        // delta log and is read back into the reconstructed result.
        Path log = tempDir.resolve("ignorable.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(
                        nm("1", MutantStatus.KILLED, "T", StakeLevel.NORMAL),
                        nm("2", MutantStatus.SURVIVED, null, StakeLevel.IGNORABLE)));

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(0);

        assertEquals(1.0, snapshot.getScore(), 0.0, "the IGNORABLE survivor is excluded, so 1/1 scored");
    }

    @Test
    void scoreExcludesAcknowledgedResults() {
        // spec: P7.2#O2, P4.3#RunSnapshot.score — an acknowledged (in-scope @Survivable) survivor is
        // excluded from the score, so one KILLED and one acknowledged survivor score 1.0, not 0.5.
        // The acknowledged fact survives the delta log and is read back into the reconstructed
        // result, so the offline score excludes it exactly as the live run did.
        Path log = tempDir.resolve("acknowledged.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(
                        nm("1", MutantStatus.KILLED, "T", StakeLevel.NORMAL, false),
                        nm("2", MutantStatus.SURVIVED, null, StakeLevel.NORMAL, true)));

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(0);

        assertEquals(1.0, snapshot.getScore(), 0.0,
                "the acknowledged survivor is excluded, so 1/1 scored");
    }

    @Test
    void acknowledgedFactSurvivesDeltaLogRoundTrip() {
        // spec: P4.1#I5, P7.2#O2 — re-reading the log yields the same records: a new mutant written
        // acknowledged is read back acknowledged. The fact the exclusion is derived from must
        // persist, or the offline score would count a result the live run excluded.
        Path log = tempDir.resolve("ack-round-trip.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null, StakeLevel.NORMAL, true)));

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(0);

        assertTrue(snapshot.getResults().get(key("1")).getAcknowledged(),
                "the acknowledged fact survives the delta-log round-trip");
    }

    @Test
    void missingAckFieldLoadsAsNotAcknowledged() {
        // spec: P7.2#I2 — the default is inert: a result record carrying no acknowledged fact (a log
        // written before acknowledgement existed) loads as not acknowledged, so old deltas still
        // load and their totals are unaffected.
        String header = "{\"run\":\"r\",\"commit\":\"c\",\"base\":null,\"configHash\":\"h\","
                + "\"schema\":1,\"tool\":\"t\",\"durationMs\":1,\"timestamp\":\"2026-01-01T00:00:00Z\"}";
        String record = "{\"new\":{\"m\":{\"h\":\"hash\",\"op\":\"bradley.FIELD_WRITES\",\"d\":\"1\","
                + "\"class\":\"com.example.Foo\",\"method\":\"run\",\"desc\":\"()I\",\"line\":42,"
                + "\"ordinal\":1},\"status\":\"SURVIVED\",\"test\":null,\"l\":\"NORMAL\"}}";
        String log = header + "\n" + record + "\n";

        RunSnapshot snapshot = HistoryStore.load(new StringReader(log)).snapshot(0);

        MutantResult result = snapshot.getResults().get(key("1"));
        assertNotNull(result, "the record loads");
        assertFalse(result.getAcknowledged(), "no ack field defaults to not acknowledged");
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

        assertEquals(first.getRuns(), second.getRuns(), "runs() is stable across loads");
        assertEquals(
                first.snapshot(0).getResults(),
                second.snapshot(0).getResults(),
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

        assertEquals(fromPath.getRuns(), fromReader.getRuns(), "same headers from both entry points");
        assertEquals(
                fromPath.snapshot(0).getResults(),
                fromReader.snapshot(0).getResults(),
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

        assertEquals(1, store.getRuns().size(), "the whitespace-only line is skipped, not parsed");
    }

    @Test
    void removedRecordShrinksReconstructedState() {
        // spec: P4.1#O7 — a mutant present in the previous run but absent in the current one is
        // reported as a removed entry naming the mutant, so the reconstructed state shrinks and a
        // stale survivor can never inflate the score. Replaying a removed record after the run-1
        // baseline must drop the mutant from run-2's snapshot.
        Path log = tempDir.resolve("removed.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null)));
        DeltaLog.append(log, header("run-2", "c2", "c1"), List.of(), List.of(),
                List.of(RemovedMutant.of(ref("1"), MutantResult.of(MutantStatus.SURVIVED, null))));

        HistoryStore store = HistoryStore.load(log);

        assertEquals(
                Map.of(),
                store.snapshot(1).getResults(),
                "the removed mutant disappears from the reconstructed state");
    }

    @Test
    void removedRecordMissingHashFieldThrowsNamingTheField() {
        // spec: P4.1#O7, P4.1#O4 — the removed entry carries the mutant's ref, so a record whose ref
        // is missing "h" cannot name the mutant; the loader must fail loudly with a diagnostic
        // naming the field rather than read a half-formed ref. This is the malformed-log failure
        // behaviour of P4.1: reject with a named diagnostic, never a partial or fabricated read.
        String log = "{\"removed\":{\"m\":{\"op\":\"bradley.FIELD_WRITES\",\"d\":\"1\"},\"status\":\"SURVIVED\"}}";

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> HistoryStore.load(new StringReader(log)));

        assertTrue(e.getMessage().contains("field 'h'"), "diagnostic names the missing field, got: " + e.getMessage());
    }

    @Test
    void headerSchemaNotANumberThrowsNamingTheField() {
        // spec: P4.1#O2 — the header's schema is enforced in the schema, not in documentation; a
        // header whose "schema" is not a number is a malformed record and must fail loudly with a
        // named diagnostic (the same failure behaviour as a missing configHash), never silently
        // coerce or default the value.
        String log = "{\"run\":\"r\",\"commit\":\"c\",\"base\":\"b\",\"configHash\":\"h\",\"schema\":\"x\",\"tool\":\"t\"}";

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> HistoryStore.load(new StringReader(log)));

        assertTrue(e.getMessage().contains("field 'schema'"), "diagnostic names the field, got: " + e.getMessage());
    }

    @Test
    void transitionRecordWithNonObjectRefThrowsNamingTheField() {
        // spec: P4.1#O4 — a transition's mutant is a key+address object; a record whose "m" is not
        // an object cannot name the mutant, so the loader must fail loudly naming "m", never read a
        // half-formed ref.
        String log = "{\"from\":\"KILLED\",\"to\":\"SURVIVED\",\"m\":\"not-an-object\"}";

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> HistoryStore.load(new StringReader(log)));

        assertTrue(e.getMessage().contains("field 'm'"), "diagnostic names the field, got: " + e.getMessage());
    }

    @Test
    void newRecordWithNonObjectValueThrowsNamingTheField() {
        // spec: P4.1#O8 — the "new" record is a single object, one per line; a record whose "new" is
        // not an object is malformed and must fail loudly naming "new", never silently coerce a
        // value into a mutant.
        String log = "{\"new\":\"not-an-object\"}";

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> HistoryStore.load(new StringReader(log)));

        assertTrue(e.getMessage().contains("field 'new'"), "diagnostic names the field, got: " + e.getMessage());
    }

    // ===== Kill tests for the SWAP_PARAMS and SCREENING_NULL survivors =====

    @Test
    void statePutUsesTheCorrectKeyAndValueDirection() {
        // spec: P4.3#I1 — HistoryStore.parse:100 (SWAP_PARAMS, "swapped the last two arguments of
        // java/util/Map.put"). The put is state.put(key, value) — the key is the mutant's key,
        // the value is the result. Swap: the map would have the wrong key→value direction.
        // The user's ruling: mock the Map impl — assert the key→value direction by reading back.
        Path log = tempDir.resolve("put-direction.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.SURVIVED, null), nm("2", MutantStatus.KILLED, "T")));

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(0);

        // The key→value direction: key("1") maps to SURVIVED, key("2") maps to KILLED.
        assertEquals(MutantStatus.SURVIVED, snapshot.getResults().get(key("1")).getStatus(),
                "key 1 maps to its own result, not key 2's");
        assertEquals(MutantStatus.KILLED, snapshot.getResults().get(key("2")).getStatus(),
                "key 2 maps to its own result, not key 1's");
        assertEquals("T", snapshot.getResults().get(key("2")).killingTest(),
                "the killing test is attached to the correct key");
    }

    @Test
    void transitionRecordWithLevelAndAcknowledgedRoundTrips() {
        // spec: P4.1#O4 — Transition.of:48 (SCREENING_NULL, "replaced the entire body with null").
        // The 5-argument factory (from, to, mutant, killingTest, level) must produce a Transition
        // with the correct level. NO_COVERAGE means the test never reached it. Kill: write a
        // transition record with a level, read it back, assert the level survived.
        Path log = tempDir.resolve("transition-level.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.KILLED, "T")));
        DeltaLog.append(log, header("run-2", "c2", "c1"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("1"), null,
                        StakeLevel.IGNORABLE)),
                List.of());

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(1);

        MutantResult result = snapshot.getResults().get(key("1"));
        assertNotNull(result, "the transition loaded");
        assertEquals(MutantStatus.SURVIVED, result.getStatus(), "the status is the transition's to-state");
        assertEquals(StakeLevel.IGNORABLE, result.getLevel(), "the level survived the transition");
    }

    @Test
    void transitionRecordWithAcknowledgedRoundTrips() {
        // spec: P4.1#O4 — the 6-argument Transition.of (from, to, mutant, killingTest, level,
        // acknowledged) must produce a Transition with the correct acknowledged flag. Kill:
        // write a transition record with acknowledged=true, read it back, assert it survived.
        Path log = tempDir.resolve("transition-ack.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(),
                List.of(nm("1", MutantStatus.KILLED, "T")));
        DeltaLog.append(log, header("run-2", "c2", "c1"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("1"), null,
                        StakeLevel.NORMAL, true)),
                List.of());

        RunSnapshot snapshot = HistoryStore.load(log).snapshot(1);

        MutantResult result = snapshot.getResults().get(key("1"));
        assertNotNull(result, "the transition loaded");
        assertTrue(result.getAcknowledged(), "the acknowledged flag survived the transition");
    }

    @Test
    void transitionRefsKeepTheKeyToRefDirection() {
        // spec: P4.1#O4 — HistoryStore.parse:100 (SWAP_PARAMS, "swapped the last two arguments of
        // java/util/Map.put"). The transition branch's refs.put(key, ref): the swap inverts the
        // direction, so getRefs() no longer finds the mutant's key. The mutant must be touched
        // only by the transition — a key the "new" branch also put would mask the swap (its
        // correctly-directed entry answers the get). Assert the direction by reading back.
        Path log = tempDir.resolve("refs-direction.jsonl");
        DeltaLog.append(log, header("run-1", "c1", "c0"), List.of(), List.of());
        DeltaLog.append(log, header("run-2", "c2", "c1"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED, ref("9"), null,
                        StakeLevel.NORMAL)),
                List.of());

        HistoryStore store = HistoryStore.load(log);

        MutantRef ref = store.getRefs().get(key("9"));
        assertNotNull(ref, "the transition's ref is found by its mutant's key");
        assertEquals(ref("9"), ref, "the ref is the transition's own mutant ref");
    }
}

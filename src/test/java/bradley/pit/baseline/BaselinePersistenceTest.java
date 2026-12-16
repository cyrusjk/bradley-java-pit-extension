/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for {@link Baseline} persistence, derived from
 * {@code docs/history/contracts/P5.3.md} and the S1 skeleton's public types only. The skeleton's
 * {@code write()} and {@code load()} throw {@link UnsupportedOperationException}, so every test
 * here is red until S5 implements them. Each test names the contract row it encodes —
 * {@code P5.3#I<n>} — or the Failure behaviour it encodes, in its {@code spec:} line.
 */
class BaselinePersistenceTest {

    @TempDir Path tempDir;

    private static MutantResult killed() {
        return MutantResult.of(MutantStatus.KILLED, "com.example.T");
    }

    private static MutantResult survived() {
        return MutantResult.of(MutantStatus.SURVIVED, null);
    }

    private static MutantKey key(String hash) {
        return MutantKey.of(hash, "bradley.FIELD_WRITES", "10");
    }

    @Test
    void baselineRoundTripsExactly() throws IOException {
        // spec: P5.3#I1 — Baseline.of(m).write(path) then Baseline.load(path) yields the same map:
        // a save/load cycle must not silently drop mutants, or the next run gates against a subset.
        Map<MutantKey, MutantResult> m = Map.of(key("a"), killed(), key("b"), survived());
        Path path = tempDir.resolve("baseline.json");

        Baseline baseline = Baseline.of(m);
        baseline.write(path);
        Map<MutantKey, MutantResult> reloaded = Baseline.load(path).getResults();

        assertEquals(m, reloaded, "a baseline round-trips the map exactly");
    }

    @Test
    void writeEmitsLinesInDeterministicKeyOrder() throws IOException {
        // spec: P5.3#I4 — the baseline is byte-stable: write() sorts by the key tuple (hash,
        // operator, delta) rather than echoing the JVM's salted Map.copyOf order, so a committed
        // baseline does not churn on regeneration.
        Map<MutantKey, MutantResult> m = new LinkedHashMap<>();
        m.put(key("ccc"), killed());
        m.put(key("aaa"), killed());
        m.put(key("bbb"), survived());
        Path path = tempDir.resolve("ordered.json");

        Baseline.of(m).write(path);
        List<String> lines = Files.readAllLines(path);

        assertEquals(3, lines.size(), "three mutants, three lines");
        assertTrue(lines.get(0).contains("\"aaa\""), "smallest hash first: " + lines.get(0));
        assertTrue(lines.get(1).contains("\"bbb\""), "middle hash second: " + lines.get(1));
        assertTrue(lines.get(2).contains("\"ccc\""), "largest hash last: " + lines.get(2));
    }

    @Test
    void streamEntryPointsMatchPathEntryPoints() throws IOException {
        // spec: P5.3#I1 — the reuse engine reads/writes through the SPI's Reader/Writer, so the
        // stream entry points must agree with the path entry points for the same bytes, or reuse
        // would key against a different snapshot than the file holds.
        Map<MutantKey, MutantResult> m = Map.of(key("a"), killed(), key("b"), survived());
        Baseline baseline = Baseline.of(m);
        Path path = tempDir.resolve("stream.jsonl");
        baseline.write(path);

        assertEquals(
                Baseline.load(path).getResults(),
                Baseline.load(new StringReader(Files.readString(path))).getResults(),
                "load(Reader) == load(Path)");

        StringWriter sw = new StringWriter();
        baseline.write(sw);
        assertEquals(Files.readString(path), sw.toString(), "write(Writer) == write(Path)");
    }

    @Test
    void loadOnMissingFileFailsLoudlyNamingThePath() {
        // spec: P5.3 Failure behaviour — a missing file must fail loudly, naming the path, never
        // fall back to an empty baseline (which would read every mutant as NEW and silently pass).
        Path path = tempDir.resolve("does-not-exist.json");

        IOException ex = assertThrows(IOException.class, () -> Baseline.load(path),
                "a missing baseline must fail, not fall back to empty");
        assertTrue(ex.getMessage().contains(path.toString()),
                "the failure names the path: " + ex.getMessage());
    }

    @Test
    void loadOnMalformedFileFailsLoudly() {
        // spec: P5.3 Failure behaviour — a malformed file fails loudly rather than yielding a
        // partial or empty baseline.
        Path path = tempDir.resolve("malformed.json");
        write(path, "{ this is not valid json");

        assertThrows(IOException.class, () -> Baseline.load(path),
                "a malformed baseline must fail, not fall back to empty");
    }

    @Test
    void fingerprintRoundTripsThroughSaveAndLoad() throws IOException {
        // spec: P3.1#I7 — the baseline records a per-class fingerprint alongside the mutant map,
        // and a save/load cycle must not drop it. P6.3 defers the coverage fingerprint itself
        // (the {"c":...,"fp":...} record); I7's "the baseline records a fingerprint" is the
        // closest resolvable row fixing that the fingerprint is part of the persisted snapshot.
        Map<MutantKey, MutantResult> results = Map.of(key("a"), killed());
        Map<String, String> fingerprints = Map.of("com.example.Foo", "fp-abc");
        Path path = tempDir.resolve("fingerprint.json");

        Baseline.of(results, fingerprints).write(path);

        assertEquals(fingerprints, Baseline.load(path).getFingerprints(),
                "the fingerprint map round-trips exactly");
    }

    @Test
    void writeEmitsFingerprintLine() throws IOException {
        // spec: P6.1#O7 — the snapshot is a record, not a cache: each class's fingerprint must be
        // written to the log (auditable), never silently dropped. P6.3 defers the coverage
        // fingerprint; O7's "recorded, not silent" is the closest resolvable row for the render
        // loop that emits the {"c":...,"fp":...} line.
        StringWriter sw = new StringWriter();

        Baseline.of(Map.of(key("a"), killed()), Map.of("com.example.Foo", "fp-abc")).write(sw);

        assertTrue(sw.toString().contains("{\"c\":\"com.example.Foo\",\"fp\":\"fp-abc\"}"),
                "the fingerprint is emitted as a {\"c\":...,\"fp\":...} line: " + sw);
    }

    @Test
    void loadOnMalformedFingerprintFailsLoudly() {
        // spec: P3.1#I7 — a fingerprint the baseline cannot trust is detected and surfaced, not
        // silently coerced: a non-string c/fp would put a non-string key or value into the coverage
        // gate. P6.3 defers the coverage fingerprint; I7's "detected and surfaced" is the closest
        // resolvable row for this rejection.
        Path path = tempDir.resolve("malformed-fingerprint.json");
        write(path, "{\"c\":123,\"fp\":\"fp-abc\"}");

        assertThrows(IOException.class, () -> Baseline.load(path),
                "a fingerprint entry whose c/fp is not a string must fail, not be coerced");
    }

    @Test
    void writeOrdersSameHashMutantsByOperatorThenDelta() throws IOException {
        // spec: P3.1#I4 — the key tuple (content hash, operator, delta) is a total order. The
        // operator tie-break is asserted here because it is deterministic: two same-hash mutants
        // with different operators always sort op-a before op-b. The delta tie-break is deliberately
        // NOT asserted — its removal leaves same-hash same-operator mutants in Map.copyOf's salted
        // iteration order, which is non-deterministic, so a delta-order assertion would be flaky
        // (see the dogfood backlog, "sort-order determinism").
        Map<MutantKey, MutantResult> m = new LinkedHashMap<>();
        m.put(MutantKey.of("same", "op-a", "delta-2"), killed());
        m.put(MutantKey.of("same", "op-a", "delta-1"), survived());
        m.put(MutantKey.of("same", "op-b", "delta-0"), killed());
        Path path = tempDir.resolve("same-hash.json");

        Baseline.of(m).write(path);
        List<String> lines = Files.readAllLines(path);

        assertEquals(3, lines.size(), "three mutants, three lines");
        assertTrue(lines.get(0).contains("\"op\":\"op-a\""), "op-a sorts before op-b: " + lines.get(0));
        assertTrue(lines.get(1).contains("\"op\":\"op-a\""), "op-a sorts before op-b: " + lines.get(1));
        assertTrue(lines.get(2).contains("\"op\":\"op-b\""), "op-b sorts last: " + lines.get(2));
    }

    @Test
    void loadOnUnknownEntryShapeFailsLoudly() {
        // spec: P5.3 Failure behaviour — an entry with neither a mutant ('h') nor a fingerprint ('c')
        // is a foreign shape; the loader must fail rather than silently drop a mutant the run produced.
        Path path = tempDir.resolve("unknown-shape.json");
        write(path, "{\"unexpected\":\"field\"}");

        assertThrows(IOException.class, () -> Baseline.load(path),
                "an unrecognised baseline entry must fail, not be silently dropped");
    }

    @Test
    void acknowledgedFactSurvivesBaselineRoundTrip() throws IOException {
        // spec: P7.2#O2 — an acknowledged (in-scope @Survivable) result carries its acknowledged
        // fact through the baseline round-trip, so the reuse engine and the offline score derive
        // the same exclusion the live run did. The ack fact must persist, or the reconstructed
        // totals would count a result the live run excluded.
        MutantResult acknowledged = MutantResult.of(MutantStatus.SURVIVED, null,
                bradley.annotations.StakeLevel.NORMAL, true);
        Map<MutantKey, MutantResult> m = Map.of(key("ack"), acknowledged);
        Path path = tempDir.resolve("ack-round-trip.json");

        Baseline.of(m).write(path);
        MutantResult reloaded = Baseline.load(path).getResults().get(key("ack"));

        assertEquals(acknowledged, reloaded, "the acknowledged fact survives the baseline round-trip");
    }

    private static void write(Path path, String content) {
        try {
            Files.writeString(path, content);
        } catch (IOException e) {
            throw new AssertionError("failed to write fixture " + path, e);
        }
    }
}

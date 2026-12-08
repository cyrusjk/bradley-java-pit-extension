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
 * {@code docs/contracts/P5.3.md} and the S1 skeleton's public types only. The skeleton's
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
        Map<MutantKey, MutantResult> reloaded = Baseline.load(path).results();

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
                Baseline.load(path).results(),
                Baseline.load(new StringReader(Files.readString(path))).results(),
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

    private static void write(Path path, String content) {
        try {
            Files.writeString(path, content);
        } catch (IOException e) {
            throw new AssertionError("failed to write fixture " + path, e);
        }
    }
}

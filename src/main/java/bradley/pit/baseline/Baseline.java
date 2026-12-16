/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.annotations.StakeLevel;
import bradley.pit.history.Json;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The prior run's snapshot: the mutant→result map plus, per class, the coverage fingerprint (P6.3).
 * Persisted as JSONL — one object per mutant, and one object per class fingerprint.
 */
public final class Baseline {

    private final Map<MutantKey, MutantResult> results;
    private final Map<String, String> fingerprints;

    private Baseline(Map<MutantKey, MutantResult> results, Map<String, String> fingerprints) {
        // Preserve the caller's iteration order: Map.copyOf salts it per JVM, so anything that
        // iterates the baseline without re-sorting would be non-deterministic across runs.
        this.results = Collections.unmodifiableMap(new LinkedHashMap<>(results));
        this.fingerprints = Map.copyOf(fingerprints);
    }

    /**
     * A baseline with no per-class coverage fingerprints.
     *
     * @param results the mutant results
     * @return the baseline
     */
    public static Baseline of(Map<MutantKey, MutantResult> results) {
        return new Baseline(results, Map.of());
    }

    /**
     * A baseline with both mutant results and per-class coverage fingerprints.
     *
     * @param results the mutant results
     * @param fingerprints per-class coverage fingerprints keyed by class name
     * @return the baseline
     */
    public static Baseline of(Map<MutantKey, MutantResult> results, Map<String, String> fingerprints) {
        return new Baseline(results, fingerprints);
    }

    /**
     * Reads a baseline JSONL file.
     *
     * @param path the file to read
     * @return the parsed baseline
     * @throws IOException when the file cannot be read or contains a malformed entry
     */
    public static Baseline load(Path path) throws IOException {
        return parse(Files.readAllLines(path, StandardCharsets.UTF_8), path.toString());
    }

    /**
     * Reads the baseline from a stream — the reuse engine's SPI input is a {@link Reader}.
     *
     * @param reader the stream to read
     * @return the parsed baseline
     * @throws IOException when the stream cannot be read or contains a malformed entry
     */
    public static Baseline load(Reader reader) throws IOException {
        return parse(new BufferedReader(reader).lines().collect(Collectors.toList()), "<baseline reader>");
    }

    @SuppressWarnings("unchecked")
    private static Baseline parse(List<String> lines, String source) throws IOException {
        Map<MutantKey, MutantResult> results = new LinkedHashMap<>();
        Map<String, String> fingerprints = new LinkedHashMap<>();
        try {
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                Map<String, Object> entry = (Map<String, Object>) Json.parse(line);
                if (entry.containsKey("h")) {
                    results.put(mutantKey(entry), mutantResult(entry));
                } else if (entry.containsKey("c")) {
                    Object c = entry.get("c");
                    Object fp = entry.get("fp");
                    if (!(c instanceof String) || !(fp instanceof String)) {
                        throw new IllegalArgumentException("fingerprint entry must carry string c/fp; got " + entry);
                    }
                    fingerprints.put((String) c, (String) fp);
                } else {
                    // An entry with neither a mutant ('h') nor a fingerprint ('c') is a foreign shape:
                    // fail loudly rather than silently drop a mutant the run actually produced.
                    throw new IllegalArgumentException("unrecognised baseline entry; got " + entry);
                }
            }
        } catch (IllegalArgumentException | ClassCastException e) {
            throw new IOException("malformed baseline " + source + ": " + e.getMessage(), e);
        }
        return Baseline.of(results, fingerprints);
    }

    private static MutantKey mutantKey(Map<String, Object> entry) {
        Object h = entry.get("h");
        Object op = entry.get("op");
        Object d = entry.get("d");
        if (!(h instanceof String) || !(op instanceof String) || !(d instanceof String)) {
            throw new IllegalArgumentException("mutant entry must carry string h/op/d fields; got " + entry);
        }
        return MutantKey.of((String) h, (String) op, (String) d);
    }

    private static MutantResult mutantResult(Map<String, Object> entry) {
        Object status = entry.get("s");
        if (!(status instanceof String)) {
            throw new IllegalArgumentException("mutant entry must carry a string s field; got " + entry);
        }
        Object killingTest = entry.get("t");
        return MutantResult.of(
                MutantStatus.valueOf((String) status),
                killingTest == null ? null : (String) killingTest,
                levelOf(entry),
                acknowledged(entry));
    }

    /** The {@code l} field, defaulting to NORMAL for pre-level baselines. */
    private static StakeLevel levelOf(Map<String, Object> entry) {
        Object level = entry.get("l");
        if (level == null) {
            return StakeLevel.NORMAL;
        }
        if (!(level instanceof String)) {
            throw new IllegalArgumentException("mutant entry must carry a string l field; got " + entry);
        }
        return StakeLevel.valueOf((String) level);
    }

    /** The {@code ack} field, defaulting to false for pre-acknowledgement baselines. */
    private static boolean acknowledged(Map<String, Object> entry) {
        Object ack = entry.get("ack");
        if (ack == null) {
            return false;
        }
        if (!(ack instanceof Boolean)) {
            throw new IllegalArgumentException("mutant entry must carry a boolean ack field; got " + entry);
        }
        return (Boolean) ack;
    }

    /**
     * Writes the baseline as deterministic JSONL to a file.
     *
     * @param path the file to write
     * @throws IOException when the file cannot be written
     */
    public void write(Path path) throws IOException {
        Files.writeString(path, render(), StandardCharsets.UTF_8);
    }

    /**
     * Writes the baseline to a stream — the reuse engine's SPI output is a {@link Writer}.
     *
     * @param writer the stream to write
     * @throws IOException when the stream cannot be written
     */
    public void write(Writer writer) throws IOException {
        writer.write(render());
    }

    private String render() {
        // Deterministic line order: results is Map.copyOf, whose iteration order is salted per-JVM,
        // so echoing it would churn a committed baseline on every regeneration. Sort by the key
        // tuple (hash, operator, delta) — a total order, since the tuple is unique per key.
        List<Map.Entry<MutantKey, MutantResult>> entries = new ArrayList<>(results.entrySet());
        entries.sort(Comparator
                .comparing((Map.Entry<MutantKey, MutantResult> e) -> e.getKey().getMethodContentHash())
                .thenComparing(e -> e.getKey().getOperatorId())
                .thenComparing(e -> e.getKey().getDeltaSignature()));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<MutantKey, MutantResult> entry : entries) {
            MutantKey key = entry.getKey();
            MutantResult result = entry.getValue();
            String killingTest = result.killingTest();
            sb.append("{\"h\":").append(Json.quote(key.getMethodContentHash()))
                    .append(",\"op\":").append(Json.quote(key.getOperatorId()))
                    .append(",\"d\":").append(Json.quote(key.getDeltaSignature()))
                    .append(",\"s\":").append(Json.quote(result.getStatus().name()))
                    .append(",\"t\":")
                    .append(killingTest == null ? "null" : Json.quote(killingTest))
                    .append(",\"l\":").append(Json.quote(result.getLevel().name()))
                    .append(",\"ack\":").append(result.getAcknowledged())
                    .append("}\n");
        }
        List<String> classNames = new ArrayList<>(fingerprints.keySet());
        classNames.sort(Comparator.naturalOrder());
        for (String className : classNames) {
            sb.append("{\"c\":").append(Json.quote(className))
                    .append(",\"fp\":").append(Json.quote(fingerprints.get(className)))
                    .append("}\n");
        }
        return sb.toString();
    }

    /**
     * The mutant results, in the order the baseline was constructed with.
     *
     * @return the mutant results
     */
    public Map<MutantKey, MutantResult> getResults() {
        return results;
    }

    /**
     * Per-class coverage fingerprints keyed by class name.
     *
     * @return the fingerprints
     */
    public Map<String, String> getFingerprints() {
        return fingerprints;
    }
}

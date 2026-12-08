/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The prior run's mutant→result map: the single source of truth for "what was covered last time".
 * Persisted as JSONL, one object per mutant.
 */
public final class Baseline {

    private final Map<MutantKey, MutantResult> results;

    private Baseline(Map<MutantKey, MutantResult> results) {
        this.results = Map.copyOf(results);
    }

    public static Baseline of(Map<MutantKey, MutantResult> results) {
        return new Baseline(results);
    }

    public static Baseline load(Path path) throws IOException {
        return parse(Files.readAllLines(path, StandardCharsets.UTF_8), path.toString());
    }

    /**
     * Reads the baseline from a stream — the reuse engine's SPI input is a {@link Reader}, so the
     * loader must not assume a {@link Path}.
     */
    public static Baseline load(Reader reader) throws IOException {
        return parse(new BufferedReader(reader).lines().collect(Collectors.toList()), "<baseline reader>");
    }

    @SuppressWarnings("unchecked")
    private static Baseline parse(List<String> lines, String source) throws IOException {
        Map<MutantKey, MutantResult> results = new LinkedHashMap<>();
        try {
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                Map<String, Object> entry = (Map<String, Object>) Json.parse(line);
                Object h = entry.get("h");
                Object op = entry.get("op");
                Object d = entry.get("d");
                Object status = entry.get("s");
                if (!(h instanceof String) || !(op instanceof String) || !(d instanceof String)
                        || !(status instanceof String)) {
                    throw new IllegalArgumentException(
                            "mutant entry must carry string h/op/d/s fields; got " + entry);
                }
                MutantKey key = MutantKey.of((String) h, (String) op, (String) d);
                Object killingTest = entry.get("t");
                MutantResult result = MutantResult.of(
                        MutantStatus.valueOf((String) status),
                        killingTest == null ? null : (String) killingTest);
                results.put(key, result);
            }
        } catch (IllegalArgumentException | ClassCastException e) {
            throw new IOException("malformed baseline " + source + ": " + e.getMessage(), e);
        }
        return Baseline.of(results);
    }

    public void write(Path path) throws IOException {
        Files.writeString(path, render(), StandardCharsets.UTF_8);
    }

    /** Writes the baseline to a stream — the reuse engine's SPI output is a {@link PrintWriter}. */
    public void write(Writer writer) throws IOException {
        writer.write(render());
    }

    private String render() {
        // Deterministic line order: results is Map.copyOf, whose iteration order is salted per-JVM,
        // so echoing it would churn a committed baseline on every regeneration. Sort by the key
        // tuple (hash, operator, delta) — a total order, since the tuple is unique per key.
        List<Map.Entry<MutantKey, MutantResult>> entries = new ArrayList<>(results.entrySet());
        entries.sort(Comparator
                .comparing((Map.Entry<MutantKey, MutantResult> e) -> e.getKey().methodContentHash())
                .thenComparing(e -> e.getKey().operatorId())
                .thenComparing(e -> e.getKey().deltaSignature()));
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<MutantKey, MutantResult> entry : entries) {
            MutantKey key = entry.getKey();
            MutantResult result = entry.getValue();
            String killingTest = result.killingTest();
            sb.append("{\"h\":").append(Json.quote(key.methodContentHash()))
                    .append(",\"op\":").append(Json.quote(key.operatorId()))
                    .append(",\"d\":").append(Json.quote(key.deltaSignature()))
                    .append(",\"s\":").append(Json.quote(result.status().name()))
                    .append(",\"t\":")
                    .append(killingTest == null ? "null" : Json.quote(killingTest))
                    .append("}\n");
        }
        return sb.toString();
    }

    public Map<MutantKey, MutantResult> results() {
        return results;
    }
}

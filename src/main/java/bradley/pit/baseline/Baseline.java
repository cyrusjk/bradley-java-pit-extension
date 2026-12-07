/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.history.Json;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    @SuppressWarnings("unchecked")
    public static Baseline load(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        Map<MutantKey, MutantResult> results = new LinkedHashMap<>();
        try {
            for (String line : lines) {
                if (line.isBlank()) {
                    continue;
                }
                Map<String, Object> entry = (Map<String, Object>) Json.parse(line);
                MutantKey key = MutantKey.of(
                        (String) entry.get("h"), (String) entry.get("op"), (String) entry.get("d"));
                Object killingTest = entry.get("t");
                MutantResult result = MutantResult.of(
                        MutantStatus.valueOf((String) entry.get("s")),
                        killingTest == null ? null : (String) killingTest);
                results.put(key, result);
            }
        } catch (IllegalArgumentException | ClassCastException e) {
            throw new IOException("malformed baseline " + path + ": " + e.getMessage(), e);
        }
        return Baseline.of(results);
    }

    public void write(Path path) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<MutantKey, MutantResult> entry : results.entrySet()) {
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
        Files.writeString(path, sb.toString(), StandardCharsets.UTF_8);
    }

    public Map<MutantKey, MutantResult> results() {
        return results;
    }
}

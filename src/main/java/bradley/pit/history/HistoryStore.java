/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.annotations.StakeLevel;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * A reconstructed view of the delta log: the runs, and the full mutant→result state at each, rebuilt
 * by replaying the deltas from the base. A configHash change between consecutive headers is a
 * re-baseline: the state is reset to that run's new mutants, never diffed as mass transitions.
 */
public final class HistoryStore {

    private final List<RunHeader> runs;
    private final List<Map<MutantKey, MutantResult>> snapshots;
    private final Map<MutantKey, MutantRef> refs;

    private HistoryStore(
            List<RunHeader> runs,
            List<Map<MutantKey, MutantResult>> snapshots,
            Map<MutantKey, MutantRef> refs) {
        this.runs = List.copyOf(runs);
        this.snapshots = List.copyOf(snapshots);
        // Preserve log order rather than Map.copyOf's per-JVM salt: callers (HistoryAnalyses,
        // reports) iterate snapshots without always re-sorting, so the order must be deterministic.
        this.refs = Collections.unmodifiableMap(new LinkedHashMap<>(refs));
    }

    public static HistoryStore load(Path logPath) {
        List<String> lines;
        try {
            lines = Files.readAllLines(logPath);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to read " + logPath, e);
        }
        return parse(lines, logPath.toString());
    }

    /**
     * Reads the log from a stream — the SPI hands the incremental-history input as a {@link Reader},
     * so the loader must not assume a {@link Path}.
     */
    public static HistoryStore load(Reader reader) {
        List<String> lines = new BufferedReader(reader).lines().collect(Collectors.toList());
        return parse(lines, "<history reader>");
    }

    private static HistoryStore parse(List<String> lines, String source) {
        List<RunHeader> headers = new ArrayList<>();
        List<Map<MutantKey, MutantResult>> snaps = new ArrayList<>();
        Map<MutantKey, MutantRef> refs = new LinkedHashMap<>();

        Map<MutantKey, MutantResult> state = new LinkedHashMap<>();
        String previousConfigHash = null;
        RunHeader currentHeader = null;

        for (int lineNo = 0; lineNo < lines.size(); lineNo++) {
            String line = lines.get(lineNo).trim();
            if (line.isEmpty()) {
                continue;
            }
            Map<String, Object> obj;
            try {
                obj = asMap(Json.parse(line));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "malformed log " + source + " line " + (lineNo + 1) + ": " + e.getMessage(), e);
            }

            if (obj.containsKey("run")) {
                if (currentHeader != null) {
                    snaps.add(orderedCopy(state));
                }
                currentHeader = parseHeader(obj);
                headers.add(currentHeader);
                if (previousConfigHash != null && !previousConfigHash.equals(currentHeader.getConfigHash())) {
                    state = new LinkedHashMap<>();
                }
                previousConfigHash = currentHeader.getConfigHash();
            } else if (obj.containsKey("from")) {
                Transition transition = parseTransition(obj);
                state.put(
                        transition.getMutant().getKey(),
                        MutantResult.of(transition.to(), transition.killingTest(),
                                transition.getLevel(), transition.getAcknowledged()));
                refs.put(transition.getMutant().getKey(), transition.getMutant());
            } else if (obj.containsKey("new")) {
                IntroducedMutant newMutant = parseNew(obj);
                state.put(newMutant.getRef().getKey(), newMutant.getResult());
                refs.put(newMutant.getRef().getKey(), newMutant.getRef());
            } else if (obj.containsKey("removed")) {
                RemovedMutant removed = parseRemoved(obj);
                state.remove(removed.getRef().getKey());
            } else {
                throw new IllegalArgumentException(
                        "unrecognized record at " + source + " line " + (lineNo + 1));
            }
        }
        if (currentHeader != null) {
            snaps.add(orderedCopy(state));
        }

        return new HistoryStore(headers, snaps, refs);
    }

    private static Map<MutantKey, MutantResult> orderedCopy(Map<MutantKey, MutantResult> state) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(state));
    }

    public List<RunHeader> getRuns() {
        return runs;
    }

    public RunSnapshot snapshot(int runIndex) {
        return new RunSnapshot(runs.get(runIndex), snapshots.get(runIndex));
    }

    /** Latest key→ref per mutant, for analyses (and the listener's delta) that must navigate to a location. */
    public Map<MutantKey, MutantRef> getRefs() {
        return refs;
    }

    private static RunHeader parseHeader(Map<String, Object> obj) {
        return RunHeader.of(
                str(obj, "run"),
                nullableString(obj.get("commit")),
                nullableString(obj.get("base")),
                str(obj, "configHash"),
                intField(obj, "schema"),
                str(obj, "tool"),
                longField(obj, "durationMs"),
                str(obj, "timestamp"));
    }

    private static Transition parseTransition(Map<String, Object> obj) {
        return Transition.of(
                MutantStatus.valueOf(str(obj, "from")),
                MutantStatus.valueOf(str(obj, "to")),
                parseRef(mapField(obj, "m")),
                nullableString(obj.get("test")),
                level(obj),
                acknowledged(obj));
    }

    private static IntroducedMutant parseNew(Map<String, Object> obj) {
        Map<String, Object> entry = mapField(obj, "new");
        return IntroducedMutant.of(
                parseRef(mapField(entry, "m")),
                MutantResult.of(
                        MutantStatus.valueOf(str(entry, "status")),
                        nullableString(entry.get("test")),
                        level(entry),
                        acknowledged(entry)));
    }

    private static RemovedMutant parseRemoved(Map<String, Object> obj) {
        Map<String, Object> entry = mapField(obj, "removed");
        return RemovedMutant.of(
                parseRef(mapField(entry, "m")),
                MutantResult.of(
                        MutantStatus.valueOf(str(entry, "status")),
                        nullableString(entry.get("test")),
                        level(entry),
                        acknowledged(entry)));
    }

    /** The {@code l} field, defaulting to NORMAL for pre-level logs so old deltas still load. */
    private static StakeLevel level(Map<String, Object> obj) {
        Object value = obj.get("l");
        if (value == null) {
            return StakeLevel.NORMAL;
        }
        if (!(value instanceof String)) {
            throw new IllegalArgumentException(missing("l", "a string"));
        }
        return StakeLevel.valueOf((String) value);
    }

    /** The {@code ack} field, defaulting to false for pre-acknowledgement logs so old deltas still load. */
    private static boolean acknowledged(Map<String, Object> obj) {
        Object value = obj.get("ack");
        if (value == null) {
            return false;
        }
        if (!(value instanceof Boolean)) {
            throw new IllegalArgumentException(missing("ack", "a boolean"));
        }
        return (Boolean) value;
    }

    private static MutantRef parseRef(Map<String, Object> m) {
        MutantKey key = MutantKey.of(str(m, "h"), str(m, "op"), str(m, "d"));
        MutantAddress address =
                MutantAddress.of(
                        str(m, "class"),
                        str(m, "method"),
                        str(m, "desc"),
                        intField(m, "line"),
                        str(m, "op"),
                        intField(m, "ordinal"));
        return MutantRef.of(key, address);
    }

    private static String str(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof String)) {
            throw new IllegalArgumentException(missing(key, "a string"));
        }
        return (String) value;
    }

    private static int intField(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException(missing(key, "a number"));
        }
        return ((Number) value).intValue();
    }

    private static long longField(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException(missing(key, "a number"));
        }
        return ((Number) value).longValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapField(Map<String, Object> obj, String key) {
        Object value = obj.get(key);
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException(missing(key, "an object"));
        }
        return (Map<String, Object>) value;
    }

    private static String missing(String key, String expected) {
        return "field '" + key + "' is missing or not " + expected;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("expected a JSON object");
        }
        return (Map<String, Object>) value;
    }

    private static @Nullable String nullableString(@Nullable Object value) {
        return value == null ? null : (String) value;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends a run's delta to the append-only, delta-encoded log: the header, the status transitions,
 * the newly-introduced mutants, and the removed mutants — one JSON object per event, nothing else.
 * The {@code configHash} is enforced here, in the schema, not in documentation: a header without one
 * is rejected before anything is written, so a config change can never silently read as a run of
 * status transitions.
 */
public final class DeltaLog {

    private static final String JSON_NULL = "null";

    private DeltaLog() {}

    public static DeltaLog append(
            Path path, RunHeader header, List<Transition> transitions,
            List<IntroducedMutant> newMutants) {
        return append(path, header, transitions, newMutants, List.of());
    }

    public static DeltaLog append(
            Path path, RunHeader header, List<Transition> transitions,
            List<IntroducedMutant> newMutants, List<RemovedMutant> removed) {
        List<String> lines = render(header, transitions, newMutants, removed);
        try {
            Files.write(
                    path,
                    lines,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("failed to append to " + path, e);
        }
        return new DeltaLog();
    }

    /**
     * Writes this run's records to a stream — the SPI hands the incremental-history output as a
     * {@link PrintWriter}, so the writer must not assume a {@link Path}.
     */
    public static DeltaLog write(
            PrintWriter out, RunHeader header, List<Transition> transitions,
            List<IntroducedMutant> newMutants, List<RemovedMutant> removed) {
        for (String line : render(header, transitions, newMutants, removed)) {
            out.println(line);
        }
        return new DeltaLog();
    }

    private static List<String> render(
            RunHeader header, List<Transition> transitions, List<IntroducedMutant> newMutants,
            List<RemovedMutant> removed) {
        String configHash = header.configHash();
        if (configHash == null || configHash.isBlank()) {
            throw new IllegalArgumentException("configHash is required in the run header");
        }

        List<String> lines =
                new ArrayList<>(transitions.size() + newMutants.size() + removed.size() + 1);
        lines.add(headerLine(header));
        for (Transition transition : transitions) {
            lines.add(transitionLine(transition));
        }
        for (IntroducedMutant newMutant : newMutants) {
            lines.add(newMutantLine(newMutant));
        }
        for (RemovedMutant removedMutant : removed) {
            lines.add(removedLine(removedMutant));
        }
        return lines;
    }

    private static String headerLine(RunHeader header) {
        String commit = header.commit();
        String base = header.baseCommit();
        return "{\"run\":"
                + Json.quote(header.runId())
                + ",\"commit\":"
                + (commit == null ? JSON_NULL : Json.quote(commit))
                + ",\"base\":"
                + (base == null ? JSON_NULL : Json.quote(base))
                + ",\"configHash\":"
                + Json.quote(header.configHash())
                + ",\"schema\":"
                + header.schema()
                + ",\"tool\":"
                + Json.quote(header.tool())
                + ",\"durationMs\":"
                + header.durationMs()
                + ",\"timestamp\":"
                + Json.quote(header.timestamp())
                + "}";
    }

    private static String transitionLine(Transition transition) {
        String killingTest = transition.killingTest();
        String test = killingTest == null ? JSON_NULL : Json.quote(killingTest);
        return "{\"from\":"
                + Json.quote(transition.from().name())
                + ",\"to\":"
                + Json.quote(transition.to().name())
                + ",\"m\":"
                + refJson(transition.mutant())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(transition.level().name())
                + ",\"ack\":"
                + transition.acknowledged()
                + "}";
    }

    private static String newMutantLine(IntroducedMutant mutant) {
        String killingTest = mutant.result().killingTest();
        String test = killingTest == null ? JSON_NULL : Json.quote(killingTest);
        return "{\"new\":{\"m\":"
                + refJson(mutant.ref())
                + ",\"status\":"
                + Json.quote(mutant.result().status().name())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(mutant.result().level().name())
                + ",\"ack\":"
                + mutant.result().acknowledged()
                + "}}";
    }

    private static String removedLine(RemovedMutant mutant) {
        String killingTest = mutant.result().killingTest();
        String test = killingTest == null ? JSON_NULL : Json.quote(killingTest);
        return "{\"removed\":{\"m\":"
                + refJson(mutant.ref())
                + ",\"status\":"
                + Json.quote(mutant.result().status().name())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(mutant.result().level().name())
                + ",\"ack\":"
                + mutant.result().acknowledged()
                + "}}";
    }

    /** The key (identity) and the address (navigation snapshot) of one mutant. */
    private static String refJson(MutantRef ref) {
        MutantKey key = ref.key();
        MutantAddress address = ref.address();
        return "{\"h\":"
                + Json.quote(key.methodContentHash())
                + ",\"op\":"
                + Json.quote(key.operatorId())
                + ",\"d\":"
                + Json.quote(key.deltaSignature())
                + ",\"class\":"
                + Json.quote(address.className())
                + ",\"method\":"
                + Json.quote(address.methodName())
                + ",\"desc\":"
                + Json.quote(address.methodDesc())
                + ",\"line\":"
                + address.sourceLine()
                + ",\"ordinal\":"
                + address.ordinalWithinLine()
                + "}";
    }
}

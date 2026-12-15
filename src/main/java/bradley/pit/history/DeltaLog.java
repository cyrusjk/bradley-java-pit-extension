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
import lombok.extern.slf4j.Slf4j;

/**
 * Appends a run's delta to the append-only, delta-encoded log: the header, the status transitions,
 * the newly-introduced mutants, and the removed mutants — one JSON object per event, nothing else.
 * The {@code configHash} is enforced here, in the schema, not in documentation: a header without one
 * is rejected before anything is written, so a config change can never silently read as a run of
 * status transitions.
 */
@Slf4j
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
        log.debug("Appending delta to history log: {}", path);
        log.debug("Config hash: {}", header.getConfigHash());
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
        String configHash = header.getConfigHash();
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
        String commit = header.getCommit();
        String base = header.baseCommit();
        return "{\"run\":"
                + Json.quote(header.getRunId())
                + ",\"commit\":"
                + (commit == null ? JSON_NULL : Json.quote(commit))
                + ",\"base\":"
                + (base == null ? JSON_NULL : Json.quote(base))
                + ",\"configHash\":"
                + Json.quote(header.getConfigHash())
                + ",\"schema\":"
                + header.getSchema()
                + ",\"tool\":"
                + Json.quote(header.getTool())
                + ",\"durationMs\":"
                + header.getDurationMs()
                + ",\"timestamp\":"
                + Json.quote(header.getTimestamp())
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
                + refJson(transition.getMutant())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(transition.getLevel().name())
                + ",\"ack\":"
                + transition.getAcknowledged()
                + "}";
    }

    private static String newMutantLine(IntroducedMutant mutant) {
        String killingTest = mutant.getResult().killingTest();
        String test = killingTest == null ? JSON_NULL : Json.quote(killingTest);
        return "{\"new\":{\"m\":"
                + refJson(mutant.getRef())
                + ",\"status\":"
                + Json.quote(mutant.getResult().getStatus().name())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(mutant.getResult().getLevel().name())
                + ",\"ack\":"
                + mutant.getResult().getAcknowledged()
                + "}}";
    }

    private static String removedLine(RemovedMutant mutant) {
        String killingTest = mutant.getResult().killingTest();
        String test = killingTest == null ? JSON_NULL : Json.quote(killingTest);
        return "{\"removed\":{\"m\":"
                + refJson(mutant.getRef())
                + ",\"status\":"
                + Json.quote(mutant.getResult().getStatus().name())
                + ",\"test\":"
                + test
                + ",\"l\":"
                + Json.quote(mutant.getResult().getLevel().name())
                + ",\"ack\":"
                + mutant.getResult().getAcknowledged()
                + "}}";
    }

    /** The key (identity) and the address (navigation snapshot) of one mutant. */
    private static String refJson(MutantRef ref) {
        MutantKey key = ref.getKey();
        MutantAddress address = ref.getAddress();
        return "{\"h\":"
                + Json.quote(key.getMethodContentHash())
                + ",\"op\":"
                + Json.quote(key.getOperatorId())
                + ",\"d\":"
                + Json.quote(key.getDeltaSignature())
                + ",\"class\":"
                + Json.quote(address.getClassName())
                + ",\"method\":"
                + Json.quote(address.getMethodName())
                + ",\"desc\":"
                + Json.quote(address.getMethodDesc())
                + ",\"line\":"
                + address.getSourceLine()
                + ",\"ordinal\":"
                + address.getOrdinalWithinLine()
                + "}";
    }
}

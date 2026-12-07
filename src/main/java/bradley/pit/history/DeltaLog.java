/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Appends a run's delta to the append-only, delta-encoded log: the header, the status transitions,
 * and (when present) the newly-introduced mutants — one JSON object per line, nothing else. The
 * {@code configHash} is enforced here, in the schema, not in documentation: a header without one
 * is rejected before anything is written, so a config change can never silently read as a run of
 * status transitions.
 */
public final class DeltaLog {

    private DeltaLog() {}

    public static DeltaLog append(
            Path path, RunHeader header, List<Transition> transitions, List<IntroducedMutant> newMutants) {
        String configHash = header.configHash();
        if (configHash == null || configHash.isBlank()) {
            throw new IllegalArgumentException("configHash is required in the run header");
        }

        List<String> lines = new ArrayList<>(transitions.size() + 2);
        lines.add(headerLine(header));
        for (Transition transition : transitions) {
            lines.add(transitionLine(transition));
        }
        if (!newMutants.isEmpty()) {
            lines.add(newMutantsLine(newMutants));
        }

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

    private static String headerLine(RunHeader header) {
        return "{\"run\":"
                + quote(header.runId())
                + ",\"commit\":"
                + quote(header.commit())
                + ",\"base\":"
                + quote(header.baseCommit())
                + ",\"configHash\":"
                + quote(header.configHash())
                + ",\"schema\":"
                + header.schema()
                + ",\"tool\":"
                + quote(header.tool())
                + "}";
    }

    private static String transitionLine(Transition transition) {
        String killingTest = transition.killingTest();
        String test = killingTest == null ? "null" : quote(killingTest);
        return "{\"from\":"
                + quote(transition.from().name())
                + ",\"to\":"
                + quote(transition.to().name())
                + ",\"m\":"
                + refJson(transition.mutant())
                + ",\"test\":"
                + test
                + "}";
    }

    private static String newMutantsLine(List<IntroducedMutant> newMutants) {
        StringBuilder sb = new StringBuilder("{\"new\":[");
        for (int i = 0; i < newMutants.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            IntroducedMutant mutant = newMutants.get(i);
            String killingTest = mutant.result().killingTest();
            String test = killingTest == null ? "null" : quote(killingTest);
            sb.append("{\"m\":")
                    .append(refJson(mutant.ref()))
                    .append(",\"status\":")
                    .append(quote(mutant.result().status().name()))
                    .append(",\"test\":")
                    .append(test)
                    .append('}');
        }
        return sb.append("]}").toString();
    }

    /** The key (identity) and the address (navigation snapshot) of one mutant. */
    private static String refJson(MutantRef ref) {
        MutantKey key = ref.key();
        MutantAddress address = ref.address();
        return "{\"h\":"
                + quote(key.methodContentHash())
                + ",\"op\":"
                + quote(key.operatorId())
                + ",\"d\":"
                + quote(key.deltaSignature())
                + ",\"class\":"
                + quote(address.className())
                + ",\"method\":"
                + quote(address.methodName())
                + ",\"desc\":"
                + quote(address.methodDesc())
                + ",\"line\":"
                + address.sourceLine()
                + ",\"ordinal\":"
                + address.ordinalWithinLine()
                + "}";
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append("\\u00");
                        sb.append(Character.forDigit((c >> 4) & 0xF, 16));
                        sb.append(Character.forDigit(c & 0xF, 16));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}

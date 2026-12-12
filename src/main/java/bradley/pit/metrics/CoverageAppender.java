/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import bradley.pit.history.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Appends one {@link CoverageEvent} as a single JSON line (one per covered class) to an append-only
 * file, then prunes it to the retention window (contract P6.6, coverage series). The retention
 * grammar is shared with {@link MetricsAppender} via {@link SeriesPruner}.
 */
public final class CoverageAppender {

    private CoverageAppender() {
    }

    public static void append(Path file, CoverageEvent event, String retention) throws IOException {
        Files.writeString(file, serialize(event) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        SeriesPruner.applyRetention(file, retention);
    }

    private static String serialize(CoverageEvent event) {
        return "{\"timestamp\":" + Json.quote(event.getTimestamp())
                + ",\"commit\":" + (event.getCommit() == null ? "null" : Json.quote(event.getCommit()))
                + ",\"className\":" + Json.quote(event.getClassName())
                + ",\"coveredLines\":" + event.getCoveredLines()
                + ",\"totalLines\":" + event.getTotalLines()
                + "}";
    }
}

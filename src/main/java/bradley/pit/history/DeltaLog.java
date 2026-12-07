/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.nio.file.Path;
import java.util.List;

/**
 * Appends a run's delta to the append-only, delta-encoded log: the header, the status transitions,
 * and the newly-introduced mutants. Enforces append-only and {@code configHash} in the schema.
 */
public final class DeltaLog {

    private DeltaLog() {}

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when append() is S5
    public static DeltaLog append(
            Path path, RunHeader header, List<Transition> transitions, List<MutantRef> newMutants) {
        throw new UnsupportedOperationException("P4.1 S1 skeleton — append() is S5");
    }
}

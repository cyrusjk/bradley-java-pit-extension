/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.nio.file.Path;
import java.util.List;

/**
 * A reconstructed view of the delta log: the runs, and the full mutant→result state at each, rebuilt
 * by replaying the deltas from the base. The log is the source of truth; this store is its in-memory
 * projection.
 */
public final class HistoryStore {

    private HistoryStore() {}

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when load() is S5
    public static HistoryStore load(Path logPath) {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — load() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when runs() is S5
    public List<RunHeader> runs() {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — runs() is S5");
    }

    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholder; removed when snapshot() is S5
    public RunSnapshot snapshot(int runIndex) {
        throw new UnsupportedOperationException("P4.3 S1 skeleton — snapshot() is S5");
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import java.util.List;

/**
 * Serializes the run's findings to a SARIF 2.1.0 document. One result per non-killed mutant; a
 * killed mutant contributes no result.
 */
public final class SarifWriter {

    private SarifWriter() {}

    @SuppressWarnings("DoNotCallSuggester")
    public static String write(List<MutationFinding> findings, String toolName) {
        throw new UnsupportedOperationException("P5.2 S1 skeleton — write() is S5");
    }
}

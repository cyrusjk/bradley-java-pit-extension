/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/**
 * The purpose an operator serves. A {@link #DEFECT_FINDING} mutant points at a specific behaviour
 * no test asserts — the fix is "add a test for this". A {@link #SCREENING} mutant only asks whether
 * a method's output is observed at all; it is the coarse first-pass tier and never grades quality,
 * only presence.
 */
public enum MutatorIntent {

    DEFECT_FINDING("defect-finding"),
    SCREENING("screening");

    private final String label;

    MutatorIntent(final String label) {
        this.label = label;
    }

    /** The value surfaced in the generated operator table. */
    public String label() {
        return label;
    }
}

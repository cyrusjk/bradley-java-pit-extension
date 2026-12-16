/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

/**
 * The inferred role of a mutated type (DESIGN.md §5, contract P8.6): one of the six §5 type roles,
 * or {@link #UNCLASSIFIED} when the heuristic finds no role signature — the default-to-mutate
 * case, never a silent suppression.
 */
public enum TypeRole {

    /** Directly-accessed service code; mutate normally. */
    PLAIN_SERVICE("plain service"),
    /** Framework-managed bean; suppress field writes when the state is not read directly. */
    FRAMEWORK_BEAN("framework bean"),
    /** Configuration holder bound reflectively; suppress field writes. */
    CONFIG_HOLDER("config holder"),
    /** Entity / DTO / serialised record; suppress field writes and contract removals. */
    ENTITY_RECORD("entity / DTO / serialised record"),
    /** Generated code; relocate field writes, suppress screening. */
    GENERATED("generated"),
    /** Test double / wiring; suppress field writes and screening. */
    TEST_DOUBLE("test double / wiring"),
    /** No role signature found; mutate by default. */
    UNCLASSIFIED("unclassified");

    private final String label;

    TypeRole(String label) {
        this.label = label;
    }

    /**
     * The DESIGN §5 wording of the role — the value the report and the trace carry.
     *
     * @return the role label
     */
    public String label() {
        return label;
    }
}

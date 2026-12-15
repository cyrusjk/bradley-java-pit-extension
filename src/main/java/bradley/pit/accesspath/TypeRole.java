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

    PLAIN_SERVICE("plain service"),
    FRAMEWORK_BEAN("framework bean"),
    CONFIG_HOLDER("config holder"),
    ENTITY_RECORD("entity / DTO / serialised record"),
    GENERATED("generated"),
    TEST_DOUBLE("test double / wiring"),
    UNCLASSIFIED("unclassified");

    private final String label;

    TypeRole(String label) {
        this.label = label;
    }

    /** The DESIGN §5 wording of the role — the value the report and the trace carry. */
    public String label() {
        return label;
    }
}

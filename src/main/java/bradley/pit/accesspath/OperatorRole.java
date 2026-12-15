/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

/**
 * The operator's column in the applicability matrix (DESIGN.md §5, contract P8.6): fieldWrite,
 * contractRemoval, declarative and screening. Shipped operators reach {@link #FIELD_WRITE} and
 * {@link #SCREENING}; {@link #CONTRACT_REMOVAL} and {@link #DECLARATIVE} name the §5 columns no
 * operator emits yet — the matrix still carries their cells so a later operator consumes them.
 * Every other operator is {@link #OTHER}: outside the matrix, always mutate.
 */
public enum OperatorRole {

    FIELD_WRITE("fieldWrite"),
    CONTRACT_REMOVAL("contractRemoval"),
    DECLARATIVE("declarative"),
    SCREENING("screening"),
    OTHER("other");

    private final String label;

    OperatorRole(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /**
     * The operator's matrix column: the two field-write operators are {@link #FIELD_WRITE}, the
     * {@code bradley.SCREENING_*} family is {@link #SCREENING}, everything else is {@link #OTHER}.
     */
    public static OperatorRole of(String operatorId) {
        if (null == operatorId) {
            return OTHER;
        }
        if ("bradley.FIELD_WRITES".equals(operatorId)
                || "bradley.FIELD_WRITES_STRICT".equals(operatorId)) {
            return FIELD_WRITE;
        }
        if (operatorId.startsWith("bradley.SCREENING_")) {
            return SCREENING;
        }
        return OTHER;
    }
}

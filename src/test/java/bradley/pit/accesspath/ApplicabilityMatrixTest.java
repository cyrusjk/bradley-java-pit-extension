/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The DESIGN §5 applicability matrix as a table (contract P8.6#O5). */
class ApplicabilityMatrixTest {

    private static AccessPathDecision decide(
            TypeRole role, OperatorRole operator, boolean stateRead) {
        return ApplicabilityMatrix.decide(role, "inferred", operator, stateRead, null);
    }

    @Test
    void everyTypeRoleByOperatorRoleCellMatchesTheDesignTable() {
        // spec: P8.6#O5 — every (typeRole × operatorRole) pair resolves to the §5 policy with a
        // non-empty reason; a §5 blank cell mutates.
        ApplicabilityPolicy[][] expected = {
            // FIELD_WRITE, CONTRACT_REMOVAL, DECLARATIVE, SCREENING
            {ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE},
            {ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE},
            {ApplicabilityPolicy.SUPPRESS, ApplicabilityPolicy.MUTATE,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE},
            {ApplicabilityPolicy.SUPPRESS, ApplicabilityPolicy.SUPPRESS,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.MUTATE},
            {ApplicabilityPolicy.RELOCATE, ApplicabilityPolicy.MUTATE,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.SUPPRESS},
            {ApplicabilityPolicy.SUPPRESS, ApplicabilityPolicy.MUTATE,
                ApplicabilityPolicy.MUTATE, ApplicabilityPolicy.SUPPRESS},
        };
        OperatorRole[] columns = {
            OperatorRole.FIELD_WRITE, OperatorRole.CONTRACT_REMOVAL,
            OperatorRole.DECLARATIVE, OperatorRole.SCREENING,
        };
        TypeRole[] roles = TypeRole.values();
        for (int r = 0; r < roles.length; r++) {
            for (int c = 0; c < columns.length; c++) {
                if (roles[r] == TypeRole.UNCLASSIFIED) {
                    continue;
                }
                AccessPathDecision decision = decide(roles[r], columns[c], true);
                String cell = roles[r] + " × " + columns[c];
                assertEquals(expected[r][c], decision.getPolicy(), cell);
                assertFalse(decision.getReason().isEmpty(), cell);
                assertFalse(decision.getTypeRoleReason().isEmpty(), cell);
            }
        }
    }

    @Test
    void frameworkBeanFieldWriteSuppressesOnlyWhenTheFieldIsNotReadDirectly() {
        // spec: P8.6#O2 — the §5 "suppress if reflective" cell: stateRead false suppresses with
        // the reflective reason, stateRead true mutates.
        AccessPathDecision reflective =
                decide(TypeRole.FRAMEWORK_BEAN, OperatorRole.FIELD_WRITE, false);
        assertEquals(ApplicabilityPolicy.SUPPRESS, reflective.getPolicy());
        assertTrue(reflective.getReason().contains("reflective"), reflective.getReason());

        AccessPathDecision direct =
                decide(TypeRole.FRAMEWORK_BEAN, OperatorRole.FIELD_WRITE, true);
        assertEquals(ApplicabilityPolicy.MUTATE, direct.getPolicy());
        assertTrue(direct.getReason().contains("framework bean × fieldWrite"), direct.getReason());
    }

    @Test
    void generatedFieldWriteRelocatesToTheGeneratingAnnotationOrDropsWithAReason() {
        // spec: P8.6#O4 — a generating annotation becomes the relocation target; without one the
        // policy stays relocate with a null target and the drop reason recorded.
        AccessPathDecision annotated = ApplicabilityMatrix.decide(
                TypeRole.GENERATED, "annotated @lombok.Generated", OperatorRole.FIELD_WRITE,
                true, "lombok.Generated");
        assertEquals(ApplicabilityPolicy.RELOCATE, annotated.getPolicy());
        assertEquals("@lombok.Generated", annotated.getRelocationTarget());
        assertTrue(annotated.getReason().contains("relocate to @lombok.Generated"),
                annotated.getReason());

        AccessPathDecision synthetic = decide(TypeRole.GENERATED, OperatorRole.FIELD_WRITE, false);
        assertEquals(ApplicabilityPolicy.RELOCATE, synthetic.getPolicy());
        assertNull(synthetic.getRelocationTarget());
        assertTrue(synthetic.getReason().contains("drop with reason"), synthetic.getReason());
    }

    @Test
    void unclassifiedAndOutOfMatrixOperatorsAlwaysMutate() {
        // spec: P8.6#O3, P8.6#I1 — default to mutate on uncertainty: an unclassified type and an
        // operator outside the matrix never suppress or relocate, and their reasons say why.
        for (OperatorRole operator : OperatorRole.values()) {
            AccessPathDecision decision = decide(TypeRole.UNCLASSIFIED, operator, false);
            assertEquals(ApplicabilityPolicy.MUTATE, decision.getPolicy(), operator.name());
            if (operator != OperatorRole.OTHER) {
                assertEquals("unclassified type: mutate by default", decision.getReason());
            }
        }
        for (TypeRole role : TypeRole.values()) {
            AccessPathDecision decision = decide(role, OperatorRole.OTHER, false);
            assertEquals(ApplicabilityPolicy.MUTATE, decision.getPolicy(), role.name());
            assertEquals("operator role outside the applicability matrix: mutate",
                    decision.getReason());
        }
    }

    @Test
    void operatorRolesMapTheShippedOperatorsToTheirMatrixColumns() {
        // spec: P8.6#O5 — the field-write operators are fieldWrite, the screening family is
        // screening, every other operator (and a null id) is outside the matrix.
        assertEquals(OperatorRole.FIELD_WRITE, OperatorRole.of("bradley.FIELD_WRITES"));
        assertEquals(OperatorRole.FIELD_WRITE, OperatorRole.of("bradley.FIELD_WRITES_STRICT"));
        assertEquals(OperatorRole.SCREENING, OperatorRole.of("bradley.SCREENING_ZERO"));
        assertEquals(OperatorRole.SCREENING, OperatorRole.of("bradley.SCREENING_VOID"));
        assertEquals(OperatorRole.OTHER, OperatorRole.of("bradley.SWAP_PARAMS"));
        assertEquals(OperatorRole.OTHER, OperatorRole.of(null));
    }
}

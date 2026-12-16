/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import org.jspecify.annotations.Nullable;

/**
 * The DESIGN §5 applicability matrix (contract P8.6): {@code (typeRole × operatorRole) → policy}
 * with policy ∈ {mutate, suppress, relocate}. Every cell carries a reason; a cell the §5 table
 * leaves blank ({@code —}) mutates by default, and an unclassified type or an operator outside the
 * matrix always mutates — the default-to-mutate-on-uncertainty rule.
 */
public final class ApplicabilityMatrix {

    private static final String REASON_NO_ENTRY = ": no matrix entry, mutate by default";

    private static final String REASON_MUTATE = ": mutate";

    private ApplicabilityMatrix() {}

    /**
     * Decides one mutant's access path: the matrix's policy for {@code (typeRole × operatorRole)}
     * and the recorded reason. {@code stateRead} resolves the one conditional cell — a framework
     * bean's field write is suppressed only when the field is not read directly (reflective access);
     * {@code generatingAnnotation} is the relocation target for a generated type whose role came
     * from an annotation, {@code null} when no annotation is identifiable.
     *
     * @param typeRole the mutated type's inferred role
     * @param typeRoleReason why the role was inferred
     * @param operatorRole the operator's matrix column
     * @param stateRead whether the mutated state is read directly
     * @param generatingAnnotation the generating annotation, or {@code null}
     * @return the decision with its policy, reason and relocation target
     */
    public static AccessPathDecision decide(
            TypeRole typeRole,
            String typeRoleReason,
            OperatorRole operatorRole,
            boolean stateRead,
            @Nullable String generatingAnnotation) {
        ApplicabilityPolicy policy = policyOf(typeRole, operatorRole, stateRead);
        String reason = reasonOf(typeRole, operatorRole, stateRead, generatingAnnotation);
        String relocationTarget = policy == ApplicabilityPolicy.RELOCATE && null != generatingAnnotation
                ? "@" + generatingAnnotation
                : null;
        return AccessPathDecision.of(
                typeRole, typeRoleReason, operatorRole, policy, reason, relocationTarget, stateRead);
    }

    private static ApplicabilityPolicy policyOf(
            TypeRole typeRole, OperatorRole operatorRole, boolean stateRead) {
        if (operatorRole == OperatorRole.OTHER || typeRole == TypeRole.UNCLASSIFIED) {
            return ApplicabilityPolicy.MUTATE;
        }
        switch (typeRole) {
            case PLAIN_SERVICE:
                return ApplicabilityPolicy.MUTATE;
            case FRAMEWORK_BEAN:
                return operatorRole == OperatorRole.FIELD_WRITE && !stateRead
                        ? ApplicabilityPolicy.SUPPRESS
                        : ApplicabilityPolicy.MUTATE;
            case CONFIG_HOLDER:
                return operatorRole == OperatorRole.FIELD_WRITE
                        ? ApplicabilityPolicy.SUPPRESS
                        : ApplicabilityPolicy.MUTATE;
            case ENTITY_RECORD:
                return operatorRole == OperatorRole.FIELD_WRITE
                        || operatorRole == OperatorRole.CONTRACT_REMOVAL
                        ? ApplicabilityPolicy.SUPPRESS
                        : ApplicabilityPolicy.MUTATE;
            case GENERATED:
                if (operatorRole == OperatorRole.FIELD_WRITE) {
                    return ApplicabilityPolicy.RELOCATE;
                }
                return operatorRole == OperatorRole.SCREENING
                        ? ApplicabilityPolicy.SUPPRESS
                        : ApplicabilityPolicy.MUTATE;
            case TEST_DOUBLE:
                return operatorRole == OperatorRole.FIELD_WRITE
                        || operatorRole == OperatorRole.SCREENING
                        ? ApplicabilityPolicy.SUPPRESS
                        : ApplicabilityPolicy.MUTATE;
            case UNCLASSIFIED:
                return ApplicabilityPolicy.MUTATE;
        }
        return ApplicabilityPolicy.MUTATE;
    }

    private static String reasonOf(
            TypeRole typeRole,
            OperatorRole operatorRole,
            boolean stateRead,
            @Nullable String generatingAnnotation) {
        if (operatorRole == OperatorRole.OTHER) {
            return "operator role outside the applicability matrix: mutate";
        }
        if (typeRole == TypeRole.UNCLASSIFIED) {
            return "unclassified type: mutate by default";
        }
        String pair = typeRole.label() + " × " + operatorRole.label();
        switch (typeRole) {
            case PLAIN_SERVICE:
                return operatorRole == OperatorRole.DECLARATIVE
                        ? pair + REASON_NO_ENTRY
                        : pair + ": direct access, mutate";
            case FRAMEWORK_BEAN:
                return operatorRole == OperatorRole.FIELD_WRITE && !stateRead
                        ? pair + ": field not read directly (reflective), suppress"
                        : pair + REASON_MUTATE;
            case CONFIG_HOLDER:
                return configHolderReason(pair, operatorRole);
            case ENTITY_RECORD:
                return entityReason(pair, operatorRole);
            case GENERATED:
                return generatedReason(pair, operatorRole, generatingAnnotation);
            case TEST_DOUBLE:
                return testDoubleReason(pair, operatorRole);
            default:
                return pair + REASON_MUTATE;
        }
    }

    private static String configHolderReason(String pair, OperatorRole operatorRole) {
        switch (operatorRole) {
            case FIELD_WRITE:
                return pair + ": binding is reflective, suppress";
            case DECLARATIVE:
                return pair + ": mutate the declaration that defines the binding";
            case CONTRACT_REMOVAL:
                return pair + REASON_NO_ENTRY;
            default:
                return pair + REASON_MUTATE;
        }
    }

    private static String entityReason(String pair, OperatorRole operatorRole) {
        if (operatorRole == OperatorRole.FIELD_WRITE) {
            return pair + ": serialisation boundary, suppress";
        }
        if (operatorRole == OperatorRole.CONTRACT_REMOVAL) {
            return pair + ": framework contract carries the state, suppress";
        }
        return pair + REASON_MUTATE;
    }

    private static String generatedReason(
            String pair, OperatorRole operatorRole, @Nullable String generatingAnnotation) {
        if (operatorRole == OperatorRole.FIELD_WRITE) {
            return null == generatingAnnotation
                    ? pair + ": generated member, no generating annotation — drop with reason"
                    : pair + ": relocate to @" + generatingAnnotation;
        }
        if (operatorRole == OperatorRole.SCREENING) {
            return pair + ": generated body, suppress";
        }
        if (operatorRole == OperatorRole.DECLARATIVE) {
            return pair + REASON_NO_ENTRY;
        }
        return pair + REASON_MUTATE;
    }

    private static String testDoubleReason(String pair, OperatorRole operatorRole) {
        if (operatorRole == OperatorRole.FIELD_WRITE) {
            return pair + ": wiring state, suppress";
        }
        if (operatorRole == OperatorRole.SCREENING) {
            return pair + ": wiring method, suppress";
        }
        if (operatorRole == OperatorRole.CONTRACT_REMOVAL) {
            return pair + REASON_NO_ENTRY;
        }
        return pair + REASON_MUTATE;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One mutant's access-path facts (DESIGN.md §5, contract P8.6): the inferred type role and why it
 * was inferred, the operator's matrix column, the policy the matrix decides, the reason for it,
 * the relocation target when the policy relocates, and whether the mutated state is read directly
 * in analysed code. The record holds facts; the taxonomy classification (SURVIVED / UNFALSIFIABLE
 * / INEFFECTIVE / DEAD) is derived downstream from these facts and the result status.
 */
public final class AccessPathDecision {

    private final TypeRole typeRole;
    private final String typeRoleReason;
    private final OperatorRole operatorRole;
    private final ApplicabilityPolicy policy;
    private final String reason;
    private final @Nullable String relocationTarget;
    private final boolean stateRead;

    private AccessPathDecision(
            TypeRole typeRole,
            String typeRoleReason,
            OperatorRole operatorRole,
            ApplicabilityPolicy policy,
            String reason,
            @Nullable String relocationTarget,
            boolean stateRead) {
        this.typeRole = Objects.requireNonNull(typeRole, "typeRole");
        this.typeRoleReason = Objects.requireNonNull(typeRoleReason, "typeRoleReason");
        this.operatorRole = Objects.requireNonNull(operatorRole, "operatorRole");
        this.policy = Objects.requireNonNull(policy, "policy");
        this.reason = Objects.requireNonNull(reason, "reason");
        this.relocationTarget = relocationTarget;
        this.stateRead = stateRead;
    }

    /**
     * Creates a decision from its facts; every fact is required except the relocation target.
     *
     * @param typeRole the mutated type's inferred role
     * @param typeRoleReason why the role was inferred
     * @param operatorRole the operator's matrix column
     * @param policy the matrix policy
     * @param reason the matrix rule in words
     * @param relocationTarget the relocation target, or {@code null}
     * @param stateRead whether the mutated state is read directly
     * @return the decision
     */
    public static AccessPathDecision of(
            TypeRole typeRole,
            String typeRoleReason,
            OperatorRole operatorRole,
            ApplicabilityPolicy policy,
            String reason,
            @Nullable String relocationTarget,
            boolean stateRead) {
        return new AccessPathDecision(
                typeRole, typeRoleReason, operatorRole, policy, reason, relocationTarget, stateRead);
    }

    /**
     * The mutated type's inferred role.
     *
     * @return the role
     */
    public TypeRole getTypeRole() {
        return typeRole;
    }

    /**
     * Why the classifier chose the role — or why the type was unclassifiable.
     *
     * @return the inference reason
     */
    public String getTypeRoleReason() {
        return typeRoleReason;
    }

    /**
     * The operator's matrix column.
     *
     * @return the operator role
     */
    public OperatorRole getOperatorRole() {
        return operatorRole;
    }

    /**
     * The matrix policy decided for the role pair.
     *
     * @return the policy
     */
    public ApplicabilityPolicy getPolicy() {
        return policy;
    }

    /**
     * The matrix rule that decided the policy, in words — the suppression/relocation reason.
     *
     * @return the recorded reason
     */
    public String getReason() {
        return reason;
    }

    /**
     * The generating annotation a relocated mutant moves to (e.g. {@code @lombok.Generated}), or
     * {@code null} when the generated role was inferred from a synthetic member — the mutant is
     * then dropped with the recorded reason.
     *
     * @return the relocation target, or {@code null}
     */
    public @Nullable String getRelocationTarget() {
        return relocationTarget;
    }

    /**
     * Whether the mutated state is read directly in analysed code: {@code false} for a field-write
     * mutant whose field no analysed class reads — the DEAD case when the policy is mutate.
     *
     * @return whether the mutated state is read
     */
    public boolean isStateRead() {
        return stateRead;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof AccessPathDecision)) {
            return false;
        }
        AccessPathDecision that = (AccessPathDecision) other;
        return stateRead == that.stateRead
                && typeRole == that.typeRole
                && typeRoleReason.equals(that.typeRoleReason)
                && operatorRole == that.operatorRole
                && policy == that.policy
                && reason.equals(that.reason)
                && Objects.equals(relocationTarget, that.relocationTarget);
    }

    @Override
    public int hashCode() {
        return Objects.hash(typeRole, typeRoleReason, operatorRole, policy, reason,
                relocationTarget, stateRead);
    }

    @Override
    public String toString() {
        return "AccessPathDecision{typeRole=" + typeRole
                + ", typeRoleReason='" + typeRoleReason
                + "', operatorRole=" + operatorRole
                + ", policy=" + policy
                + ", reason='" + reason
                + "', relocationTarget='" + relocationTarget
                + "', stateRead=" + stateRead
                + '}';
    }
}

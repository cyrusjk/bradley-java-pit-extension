/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import bradley.annotations.MutateScope;
import java.util.Objects;
import java.util.Set;

/**
 * One {@code @Mutate} occurrence's declared fact (contract P7.4): the listed operator ids, whether
 * the {@code operators} member was written (an explicitly empty array is inert and warned about),
 * and whether the policy narrows or widens.
 */
public final class MutateDeclaration {

    private final boolean operatorsSeen;
    private final Set<String> operators;
    private final MutateScope scope;

    public MutateDeclaration(boolean operatorsSeen, Set<String> operators, MutateScope scope) {
        this.operatorsSeen = operatorsSeen;
        this.operators = Set.copyOf(Objects.requireNonNull(operators, "operators"));
        this.scope = Objects.requireNonNull(scope, "scope");
    }

    public boolean getOperatorsSeen() {
        return operatorsSeen;
    }

    public Set<String> getOperators() {
        return operators;
    }

    public MutateScope getScope() {
        return scope;
    }

    /** An explicitly empty array: inert, warned about (P7.2/P7.4 convention). */
    public boolean getExplicitlyEmpty() {
        return operatorsSeen && operators.isEmpty();
    }

    /** No operators to act on: the declaration has no effect on the policy. */
    public boolean isInert() {
        return operators.isEmpty();
    }
}

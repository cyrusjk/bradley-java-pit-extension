/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.predicate;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * {@code Predicate.negate()} and {@code Predicate.not(x)}: the negation is removed, so the receiver
 * (for {@code negate}) or the argument (for {@code not}) becomes the result. Contract:
 * {@code docs/contracts/P2.8.md}.
 */
public final class RemovePredicateNegationMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.REMOVE_PREDICATE_NEGATION";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("P2.8 skeleton — implemented at S5");
    }

    @Override
    public String getGloballyUniqueId() {
        return ID;
    }

    @Override
    public String getName() {
        return ID;
    }

    @Override
    public String description() {
        return "removed the Predicate negation (negate()/not())";
    }
}

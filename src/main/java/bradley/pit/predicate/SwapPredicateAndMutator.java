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
 * {@code Predicate.and(x)} rewritten to {@code Predicate.or(x)}: the receiver and argument are
 * unchanged, only the method name differs. Contract: {@code docs/contracts/P2.8.md}.
 */
public final class SwapPredicateAndMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_PREDICATE_AND";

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
        return "swapped Predicate.and for Predicate.or";
    }
}

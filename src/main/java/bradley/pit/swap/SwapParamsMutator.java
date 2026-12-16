/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.swap;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import bradley.pit.frame.SwapParamsBase;

/**
 * {@code SWAP_PARAMS}: the last two arguments of a method call exchange values, when they share an
 * erased type and are not the same parameter. Owner-agnostic — any static or instance call.
 *
 * <p>Contract: {@code docs/history/contracts/P2.2.md}.
 */
public final class SwapParamsMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_PARAMS";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapParamsBase(this, context, methodInfo, methodVisitor);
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
        return "swapped the order of the last two arguments";
    }
}

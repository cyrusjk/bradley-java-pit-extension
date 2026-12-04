/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Skeleton for the {@code SWAP_ALL_MATCH} operator — signature only, body unimplemented. This is the
 * shape a blind test author compiles against; the real body is written after the tests exist.
 *
 * <p>Contract: {@code docs/contracts/P2.2.md}.
 */
public final class SwapAllMatchMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_ALL_MATCH";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public String getGloballyUniqueId() {
        return ID;
    }

    @Override
    public String getName() {
        return ID;
    }
}

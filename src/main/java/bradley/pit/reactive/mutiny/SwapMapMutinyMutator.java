/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive.mutiny;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Swaps {@code Multi.flatMap} ⇄ {@code Multi.concatMap} (a pure name rename). See
 * {@code docs/contracts/P2.12.md}.
 */
public final class SwapMapMutinyMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP_MUTINY";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("P2.12 S1 skeleton — create() is S5");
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
        return "swapped a Mutiny Multi flattening combinator (flatMap/concatMap) for the other";
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;

/** Removes an owner-typed call, deleting the argument expression so it is never evaluated. */
public final class StrictRemoveChainedCallMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.REMOVE_CHAINED_CALL_STRICT";

    public StrictRemoveChainedCallMutator() {
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("P2.3 not implemented");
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

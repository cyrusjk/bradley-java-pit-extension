/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;

/**
 * Removes a {@code Stream.filter} stage by substituting a pass-through call.
 *
 * <p>Frame-neutral by construction: the substitution pops the same two values and pushes the same
 * one, so no stack shape has to be modelled to make the mutant legal. The predicate is passed but
 * never invoked; the expression that <em>builds</em> it still runs. That difference is deliberate and
 * is why {@link StrictRemoveStreamFilterMutator} exists as a separate operator rather than a flag.
 */
public final class RemoveStreamFilterMutator implements MethodMutatorFactory {

    /** The id a user writes in {@code mutators=}. */
    public static final String ID = "bradley.REMOVE_STREAM_FILTER";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new Swap(context, methodInfo, methodVisitor, this);
    }

    @Override
    public String getGloballyUniqueId() {
        // PIT dedupes mutations by id, and the id is this string — not the class name. Two operators
        // rewriting the same instruction must still have distinct ids, or the second is dropped.
        return ID;
    }

    @Override
    public String getName() {
        return ID;
    }

    /** Named so the base class can be package-private and still be extended. */
    private static final class Swap extends FilterMutatorBase {
        private Swap(final MutationContext context, final MethodInfo methodInfo,
                final MethodVisitor delegate, final MethodMutatorFactory factory) {
            super(factory, context, methodInfo, delegate, Mode.SWAP);
        }
    }
}

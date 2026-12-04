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
 * Removes a {@code Stream.filter} stage together with the instructions that build its argument.
 *
 * <p>Stricter than {@link RemoveStreamFilterMutator}: a side-effecting argument expression is not
 * evaluated either, which is what "removal" means literally. The cost is real — a site whose
 * argument spans a jump target cannot be deleted cleanly, and is reported as unmutated rather than
 * guessed at.
 */
public final class StrictRemoveStreamFilterMutator implements MethodMutatorFactory {

    /** The id a user writes in {@code mutators=}. */
    public static final String ID = "bradley.REMOVE_STREAM_FILTER_STRICT";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new Strict(context, methodInfo, methodVisitor, this);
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

    private static final class Strict extends FilterMutatorBase {
        private Strict(final MutationContext context, final MethodInfo methodInfo,
                final MethodVisitor delegate, final MethodMutatorFactory factory) {
            super(factory, context, methodInfo, delegate, Mode.STRICT);
        }
    }
}

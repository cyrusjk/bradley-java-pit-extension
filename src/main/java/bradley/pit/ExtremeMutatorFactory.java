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
 * Common body of the extreme-mutation factories: one id, selectable via {@code mutators=}. Each
 * concrete factory is a slice of the C6 constant lattice (void, boolean, numeric, empty-instance,
 * null). The body is replaced wholesale, so there is no site predicate and no frame simulation.
 */
abstract class ExtremeMutatorFactory implements MethodMutatorFactory {

    private final String id;

    ExtremeMutatorFactory(final String id) {
        this.id = id;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("extreme mutation is not yet implemented");
    }

    @Override
    public String getGloballyUniqueId() {
        return id;
    }

    @Override
    public String getName() {
        return id;
    }
}

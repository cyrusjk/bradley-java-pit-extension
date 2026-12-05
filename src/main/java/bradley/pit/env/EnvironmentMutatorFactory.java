/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Common body of the environment-mutation factories: one id, selectable via {@code mutators=}. Each
 * concrete factory is one environment dimension (clock, locale, charset×2, env); the boundary value
 * is the whole of the semantics, so the factory carries only the id and the description the report
 * prints. The mutation is a frame-neutral value substitution, so there is no site predicate shared
 * across dimensions and no frame simulation.
 *
 * <p>Contract: {@code docs/contracts/P2.5.md}.
 */
abstract class EnvironmentMutatorFactory implements MethodMutatorFactory {

    private final String id;
    private final String description;

    EnvironmentMutatorFactory(final String id, final String description) {
        this.id = id;
        this.description = description;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException(
                "skeleton: environment operator not yet implemented: " + description);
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

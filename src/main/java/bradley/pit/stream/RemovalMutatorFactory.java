/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import bradley.pit.frame.RemoveCallBase;

/**
 * Common body of the {@code Stream} removal factories: one id, one stage, one mode. Each concrete
 * class has its own {@code getName()}, so each id is independently selectable via {@code mutators=}.
 */
abstract class RemovalMutatorFactory implements MethodMutatorFactory {

    private final String id;
    private final StreamStage stage;
    private final RemoveCallBase.Mode mode;

    RemovalMutatorFactory(final String id, final StreamStage stage,
            final RemoveCallBase.Mode mode) {
        this.id = id;
        this.stage = stage;
        this.mode = mode;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new RemoveCallBase(this, context, methodInfo, methodVisitor, mode, stage,
                "removed the Stream." + stage.getName() + " stage");
    }

    @Override
    public String getGloballyUniqueId() {
        // PIT dedupes mutations by id, and the id is this string — not the class name. Two operators
        // rewriting the same instruction must still have distinct ids, or the second is dropped.
        return id;
    }

    @Override
    public String getName() {
        return id;
    }

    @Override
    public String description() {
        return "removed the Stream." + stage.getName() + " stage"
                + (mode == RemoveCallBase.Mode.STRICT ? " and its argument" : "");
    }
}

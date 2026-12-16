/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

import bradley.pit.frame.RemoveFieldWriteBase;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Removes a write to a non-static field and the instructions that produced the value, so a
 * side-effecting value expression does not run. See {@code docs/history/contracts/P2.11.md}.
 */
public final class FieldWritesStrictMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.FIELD_WRITES_STRICT";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new RemoveFieldWriteBase(this, context, methodInfo, methodVisitor,
                RemoveFieldWriteBase.Mode.STRICT);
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
        return "removed the write to a non-static field and its value expression";
    }
}

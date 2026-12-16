/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.vararg;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import bradley.pit.frame.VarargMutatorBase;

/**
 * Appends a copy of the last element of an inline trailing array literal at a call site — the
 * bytecode shape of a varargs call {@code f(a, b)} becomes {@code f(a, b, b)} (the last value
 * re-evaluated). The array length is incremented and a copy of the last element's store block is
 * appended. Contract: {@code docs/history/contracts/P2.9.md}.
 */
public final class AddLastVarargMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.ADD_LAST_VARARG";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new VarargMutatorBase(this, context, methodInfo, methodVisitor,
                VarargMutatorBase.Direction.ADD);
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
        return "added a copy of the last varargs argument (one more trailing element)";
    }
}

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
 * Drops the last element of an inline trailing array literal at a call site — the bytecode shape of
 * a varargs call {@code f(a, b, c)} or an explicit trailing array {@code f(new T[]{a, b})}. The
 * array length is decremented and the last element's store block is deleted. Contract:
 * {@code docs/history/contracts/P2.9.md}.
 */
public final class RemoveLastVarargMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.REMOVE_LAST_VARARG";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new VarargMutatorBase(this, context, methodInfo, methodVisitor,
                VarargMutatorBase.Direction.REMOVE);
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
        return "dropped the last varargs argument (last element of the trailing array)";
    }
}

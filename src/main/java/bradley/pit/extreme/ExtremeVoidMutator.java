/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.extreme;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Type;

/** Extreme mutation of a {@code void} method: the body is removed, nothing is returned. */
public final class ExtremeVoidMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_VOID";

    public ExtremeVoidMutator() {
        super(ID, "removed the entire body of the method");
    }

    @Override
    boolean matches(final MethodInfo methodInfo) {
        return sliceOf(methodInfo.getReturnType()) == Slice.VOID;
    }

    @Override
    void emitConstant(final Type returnType, final MethodVisitor mv) {
        // void: no value to emit
    }
}

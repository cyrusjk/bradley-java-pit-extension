/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/** Screening mutation of every other reference-typed method: the body returns {@code null}. */
public final class ScreeningNullMutator extends ScreeningMutatorFactory {

    public static final String ID = "bradley.SCREENING_NULL";

    public ScreeningNullMutator() {
        super(ID, "replaced the entire body with null");
    }

    @Override
    boolean matches(final MethodInfo methodInfo) {
        return sliceOf(methodInfo.getReturnType()) == Slice.NULL;
    }

    @Override
    void emitConstant(final Type returnType, final MethodVisitor mv) {
        mv.visitInsn(Opcodes.ACONST_NULL);
    }
}

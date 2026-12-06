/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/** Screening mutation of a {@code boolean}/{@code Boolean} method: the body returns {@code false}. */
public final class ScreeningBooleanMutator extends ScreeningMutatorFactory {

    public static final String ID = "bradley.SCREENING_BOOLEAN";

    public ScreeningBooleanMutator() {
        super(ID, "replaced the entire body with false");
    }

    @Override
    boolean matches(final MethodInfo methodInfo) {
        return sliceOf(methodInfo.getReturnType()) == Slice.BOOLEAN;
    }

    @Override
    void emitConstant(final Type returnType, final MethodVisitor mv) {
        if (returnType.getSort() == Type.OBJECT) {
            mv.visitFieldInsn(Opcodes.GETSTATIC, "java/lang/Boolean", "FALSE", "Ljava/lang/Boolean;");
        } else {
            mv.visitInsn(Opcodes.ICONST_0); // false
        }
    }
}

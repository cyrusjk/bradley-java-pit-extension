/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/** Screening mutation of a numeric method (primitive or boxed): the body returns the type's zero. */
@SuppressWarnings("PMD.AvoidDuplicateLiterals") // "valueOf" is a JVM method name, not a magic string
public final class ScreeningZeroMutator extends ScreeningMutatorFactory {

    public static final String ID = "bradley.SCREENING_ZERO";

    public ScreeningZeroMutator() {
        super(ID, "replaced the entire body with zero");
    }

    @Override
    boolean matches(final MethodInfo methodInfo) {
        return sliceOf(methodInfo.getReturnType()) == Slice.ZERO;
    }

    @Override
    void emitConstant(final Type returnType, final MethodVisitor mv) {
        switch (returnType.getSort()) {
            case Type.BYTE: case Type.SHORT: case Type.INT: case Type.CHAR:
                mv.visitInsn(Opcodes.ICONST_0);
                break;
            case Type.LONG:
                mv.visitInsn(Opcodes.LCONST_0);
                break;
            case Type.FLOAT:
                mv.visitInsn(Opcodes.FCONST_0);
                break;
            case Type.DOUBLE:
                mv.visitInsn(Opcodes.DCONST_0);
                break;
            default:
                boxedZero(returnType.getInternalName(), mv);
                break;
        }
    }

    private static void boxedZero(final String internalName, final MethodVisitor mv) {
        // The boxed zero is the cached valueOf result; bytecode-level int/short/byte/char are all 'I'.
        switch (internalName) {
            case "java/lang/Integer":
                mv.visitInsn(Opcodes.ICONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "valueOf",
                        "(I)Ljava/lang/Integer;", false);
                break;
            case "java/lang/Long":
                mv.visitInsn(Opcodes.LCONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Long", "valueOf",
                        "(J)Ljava/lang/Long;", false);
                break;
            case "java/lang/Float":
                mv.visitInsn(Opcodes.FCONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "valueOf",
                        "(F)Ljava/lang/Float;", false);
                break;
            case "java/lang/Double":
                mv.visitInsn(Opcodes.DCONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Double", "valueOf",
                        "(D)Ljava/lang/Double;", false);
                break;
            case "java/lang/Short":
                mv.visitInsn(Opcodes.ICONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Short", "valueOf",
                        "(S)Ljava/lang/Short;", false);
                break;
            case "java/lang/Byte":
                mv.visitInsn(Opcodes.ICONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Byte", "valueOf",
                        "(B)Ljava/lang/Byte;", false);
                break;
            case "java/lang/Character":
                mv.visitInsn(Opcodes.ICONST_0);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Character", "valueOf",
                        "(C)Ljava/lang/Character;", false);
                break;
            default:
                throw new IllegalStateException("not a boxed numeric: " + internalName);
        }
    }
}

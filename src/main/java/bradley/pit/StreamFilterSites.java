/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/** What a {@code Stream.filter} call site is, and what each instruction does to stack depth. */
final class StreamFilterSites {

    static final String STREAM = "java/util/stream/Stream";
    static final String FILTER = "filter";
    static final String FILTER_DESC =
            "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;";

    /** Descriptor of the pass-through used by the swap mutant: the receiver becomes an argument. */
    static final String PASS_THROUGH_DESC =
            "(Ljava/util/stream/Stream;Ljava/util/function/Predicate;)Ljava/util/stream/Stream;";

    private StreamFilterSites() {
    }

    /** True only for the exact owner, name, descriptor and interface flag of {@code Stream.filter}. */
    static boolean isFilter(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        return opcode == Opcodes.INVOKEINTERFACE
                && itf
                && STREAM.equals(owner)
                && FILTER.equals(name)
                && FILTER_DESC.equals(desc);
    }

    private static int slots(final String desc) {
        if (null == desc) {
            return 0;
        }
        final Type type = Type.getType(desc);
        return type.getSize() > 0 && type.getSort() != Type.VOID ? type.getSize() : 0;
    }

    private static int argSlots(final String desc) {
        if (null == desc) {
            return 0;
        }
        int total = 0;
        for (final Type arg : Type.getArgumentTypes(desc)) {
            total += arg.getSize();
        }
        return total;
    }

    private static int retSlots(final String desc) {
        if (null == desc) {
            return 0;
        }
        final Type ret = Type.getReturnType(desc);
        return ret.getSort() == Type.VOID ? 0 : ret.getSize();
    }

    /**
     * Net change in operand-stack depth caused by one instruction; {@code Integer.MIN_VALUE} when the
     * opcode is not modelled. Callers treat "not modelled" as "this method cannot be analysed" rather
     * than as zero.
     */
    static int delta(final int opcode, final String owner, final String name,
            final String desc, final int dims, final Object constant) {
        switch (opcode) {
            case Opcodes.NOP:
            case Opcodes.IINC:
                return 0;
            case Opcodes.ACONST_NULL:
            case Opcodes.ICONST_M1: case Opcodes.ICONST_0: case Opcodes.ICONST_1:
            case Opcodes.ICONST_2: case Opcodes.ICONST_3: case Opcodes.ICONST_4:
            case Opcodes.ICONST_5:
            case Opcodes.FCONST_0: case Opcodes.FCONST_1: case Opcodes.FCONST_2:
            case Opcodes.BIPUSH: case Opcodes.SIPUSH:
            case Opcodes.ILOAD: case Opcodes.FLOAD: case Opcodes.ALOAD:
                return 1;
            case Opcodes.LCONST_0: case Opcodes.LCONST_1:
            case Opcodes.DCONST_0: case Opcodes.DCONST_1:
            case Opcodes.LLOAD: case Opcodes.DLOAD:
                return 2;
            case Opcodes.LDC:
                return null != constant && (constant instanceof Long || constant instanceof Double) ? 2 : 1;
            case Opcodes.ISTORE: case Opcodes.FSTORE: case Opcodes.ASTORE:
                return -1;
            case Opcodes.LSTORE: case Opcodes.DSTORE:
                return -2;
            case Opcodes.IALOAD: case Opcodes.FALOAD: case Opcodes.AALOAD:
            case Opcodes.BALOAD: case Opcodes.CALOAD: case Opcodes.SALOAD:
                return -1;
            case Opcodes.LALOAD: case Opcodes.DALOAD:
                return 0;
            case Opcodes.IASTORE: case Opcodes.FASTORE: case Opcodes.AASTORE:
            case Opcodes.BASTORE: case Opcodes.CASTORE: case Opcodes.SASTORE:
                return -3;
            case Opcodes.LASTORE: case Opcodes.DASTORE:
                return -4;
            case Opcodes.POP: return -1;
            case Opcodes.POP2: return -2;
            case Opcodes.DUP: case Opcodes.DUP_X1: case Opcodes.DUP_X2: return 1;
            case Opcodes.DUP2: case Opcodes.DUP2_X1: case Opcodes.DUP2_X2: return 2;
            case Opcodes.SWAP: return 0;
            case Opcodes.IADD: case Opcodes.ISUB: case Opcodes.IMUL: case Opcodes.IDIV:
            case Opcodes.IREM: case Opcodes.ISHL: case Opcodes.ISHR: case Opcodes.IUSHR:
            case Opcodes.IAND: case Opcodes.IOR: case Opcodes.IXOR:
            case Opcodes.FADD: case Opcodes.FSUB: case Opcodes.FMUL: case Opcodes.FDIV:
            case Opcodes.FREM: case Opcodes.FCMPL: case Opcodes.FCMPG:
                return -1;
            case Opcodes.LADD: case Opcodes.LSUB: case Opcodes.LMUL: case Opcodes.LDIV:
            case Opcodes.LREM: case Opcodes.LSHL: case Opcodes.LSHR: case Opcodes.LUSHR:
            case Opcodes.LAND: case Opcodes.LOR: case Opcodes.LXOR:
            case Opcodes.DADD: case Opcodes.DSUB: case Opcodes.DMUL: case Opcodes.DDIV:
            case Opcodes.DREM:
                return -2;
            case Opcodes.LCMP: return -3;
            case Opcodes.DCMPL: case Opcodes.DCMPG: return -3;
            case Opcodes.INEG: case Opcodes.FNEG:
                return 0;
            case Opcodes.LNEG: case Opcodes.DNEG: case Opcodes.I2F: case Opcodes.I2B:
            case Opcodes.I2C: case Opcodes.I2S: case Opcodes.F2I: case Opcodes.L2D:
            case Opcodes.D2L: case Opcodes.CHECKCAST: case Opcodes.INSTANCEOF:
            case Opcodes.ARRAYLENGTH: case Opcodes.NEWARRAY: case Opcodes.ANEWARRAY:
                return 0;
            case Opcodes.I2L: case Opcodes.I2D: case Opcodes.F2L: case Opcodes.F2D:
                return 1;
            case Opcodes.L2I: case Opcodes.L2F: case Opcodes.D2I: case Opcodes.D2F:
                return -1;
            case Opcodes.IFEQ: case Opcodes.IFNE: case Opcodes.IFLT: case Opcodes.IFGE:
            case Opcodes.IFGT: case Opcodes.IFLE: case Opcodes.IFNULL:
            case Opcodes.IFNONNULL:
                return -1;
            case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE: case Opcodes.IF_ICMPLT:
            case Opcodes.IF_ICMPGE: case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
            case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
                return -2;
            case Opcodes.GOTO: case Opcodes.JSR: case Opcodes.RET:
                return 0;
            case Opcodes.TABLESWITCH: case Opcodes.LOOKUPSWITCH:
                return -1;
            case Opcodes.IRETURN: case Opcodes.FRETURN: case Opcodes.ARETURN:
                return -1;
            case Opcodes.LRETURN: case Opcodes.DRETURN:
                return -2;
            case Opcodes.RETURN: return 0;
            case Opcodes.GETSTATIC: return slots(desc);
            case Opcodes.PUTSTATIC: return -slots(desc);
            case Opcodes.GETFIELD: return slots(desc) - 1;
            case Opcodes.PUTFIELD: return -slots(desc) - 1;
            case Opcodes.INVOKEVIRTUAL: case Opcodes.INVOKESPECIAL: case Opcodes.INVOKEINTERFACE:
                return retSlots(desc) - argSlots(desc) - 1;
            case Opcodes.INVOKESTATIC: case Opcodes.INVOKEDYNAMIC:
                return retSlots(desc) - argSlots(desc);
            case Opcodes.NEW: return 1;
            case Opcodes.ATHROW: case Opcodes.MONITORENTER: case Opcodes.MONITOREXIT:
                return -1;
            case Opcodes.MULTIANEWARRAY:
                return 1 - dims;
            default:
                return Integer.MIN_VALUE;
        }
    }
}

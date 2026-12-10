/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import java.util.HashMap;
import java.util.Map;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Extracts a method's canonical instruction stream from class bytes: every instruction's opcode
 * (its integer value) plus its resolved operands, name- and descriptor-free (P3.1 I7). ASM delivers
 * operands already resolved (owner/name/descriptor, not pool index), so the stream is pool-order
 * independent; debug and frame info are skipped, so line shifts and local renames leave it
 * unchanged. The opcode is its integer value because PIT's relocated ASM omits the {@code util}
 * package (the name lookup).
 */
public final class InstructionStream {

    private InstructionStream() {}

    public static String extract(byte[] classBytes, String methodName, String methodDesc) {
        ClassReader reader = new ClassReader(classBytes);
        StringBuilder stream = new StringBuilder();
        boolean[] found = {false};
        reader.accept(
                new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String desc, String signature, String[] exceptions) {
                        if (!name.equals(methodName) || !desc.equals(methodDesc)) {
                            return null;
                        }
                        found[0] = true;
                        return new StreamMethodVisitor(stream);
                    }
                },
                ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (!found[0]) {
            throw new IllegalArgumentException("method not found: " + methodName + methodDesc);
        }
        return stream.toString();
    }

    private static final class StreamMethodVisitor extends MethodVisitor {

        // The visitor is created fresh per extract() call and discarded with it, so the accumulator
        // never outlives its owning scope.
        @SuppressWarnings("PMD.AvoidStringBufferField")
        private final StringBuilder stream;

        // Stable, order-of-first-reference label ids so jump/switch targets join the canonical
        // stream: two methods whose control flow differs only in where a branch lands must not
        // collide on the hash. The id is assigned on first reference, so it is independent of
        // byte offset and pool order.
        private final Map<Label, Integer> labelIds = new HashMap<>();

        StreamMethodVisitor(StringBuilder stream) {
            super(Opcodes.ASM9);
            this.stream = stream;
        }

        private int labelId(Label label) {
            return labelIds.computeIfAbsent(label, k -> labelIds.size());
        }

        private void emit(String instruction) {
            if (stream.length() > 0) {
                stream.append('\n');
            }
            stream.append(instruction);
        }

        @Override
        public void visitInsn(int opcode) {
            emit(String.valueOf(opcode));
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            emit(opcode + " " + operand);
        }

        @Override
        public void visitVarInsn(int opcode, int var) {
            emit(opcode + " " + var);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            emit(opcode + " " + type);
        }

        @Override
        public void visitFieldInsn(int opcode, String owner, String name, String desc) {
            emit(opcode + " " + owner + "." + name + " " + desc);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            emit(opcode + " " + owner + "." + name + desc);
        }

        @Override
        public void visitInvokeDynamicInsn(String name, String desc, Handle bsm, Object... args) {
            emit(Opcodes.INVOKEDYNAMIC + " " + name + desc + " " + bsm);
            for (Object arg : args) {
                emit("  " + arg);
            }
        }

        @Override
        public void visitLabel(Label label) {
            // The label's position in the stream is part of the control-flow topology: two methods
            // with the same instruction list but a branch landing at a different point must not
            // collide. Emitting the label at its definition point captures that position; the jump's
            // `->L<n>` reference then names which label it lands on.
            emit("L" + labelId(label) + ":");
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            emit(opcode + " ->L" + labelId(label));
        }

        @Override
        public void visitLdcInsn(Object cst) {
            emit(Opcodes.LDC + " " + cst);
        }

        @Override
        public void visitIincInsn(int var, int increment) {
            emit(Opcodes.IINC + " " + var + " " + increment);
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
            StringBuilder sb = new StringBuilder(String.valueOf(Opcodes.TABLESWITCH))
                    .append(' ').append(min).append(' ').append(max)
                    .append(" d->L").append(labelId(dflt));
            for (Label label : labels) {
                sb.append(" ->L").append(labelId(label));
            }
            emit(sb.toString());
        }

        @Override
        public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
            StringBuilder sb = new StringBuilder(String.valueOf(Opcodes.LOOKUPSWITCH))
                    .append(" d->L").append(labelId(dflt));
            for (int i = 0; i < keys.length; i++) {
                sb.append(' ').append(keys[i]).append("->L").append(labelId(labels[i]));
            }
            emit(sb.toString());
        }

        @Override
        public void visitMultiANewArrayInsn(String desc, int dims) {
            emit(Opcodes.MULTIANEWARRAY + " " + desc + " " + dims);
        }

        @Override
        public void visitTryCatchBlock(Label start, Label end, Label handler, String type) {
            // The exception table is control-flow content: which exceptions a handler catches and the
            // range it protects are behaviour, so a catch-type or try-range change must change the
            // stream. `type` is null for a finally (catch-all) handler; `*` marks it as distinct.
            emit("TRY " + labelId(start) + ".." + labelId(end) + " -> " + labelId(handler)
                    + " " + (type == null ? "*" : type));
        }
    }
}

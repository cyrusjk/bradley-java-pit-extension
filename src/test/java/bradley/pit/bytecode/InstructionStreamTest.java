/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P5.6 instruction-stream extractor, derived from
 * {@code docs/history/contracts/P5.6.md} and the S1 skeleton's public API only. {@link InstructionStream}
 * throws, so every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P5.6#O<n>} or {@code P5.6#I<n>} — in its {@code spec:} line.
 */
class InstructionStreamTest {

    @Test
    void extractIsDeterministicForTheSameBytes() {
        // spec: P5.6#I1 — the same class bytes yield the same stream every time, so the content hash
        // never flaps between runs.
        byte[] bytes = runOnly("com.example.Foo", "run", Opcodes.ICONST_1);

        assertEquals(InstructionStream.extract(bytes, "run", "()I"),
                InstructionStream.extract(bytes, "run", "()I"));
    }

    @Test
    void streamIsNameAndDescriptorFree() {
        // spec: P5.6#I2 — the stream excludes the method name and descriptor, so a rename leaves the
        // content hash unchanged.
        byte[] bytes = runOnly("com.example.Foo", "run", Opcodes.ICONST_1);

        String stream = InstructionStream.extract(bytes, "run", "()I");

        assertFalse(stream.contains("run"), "the stream must not carry the method name");
        assertFalse(stream.contains("()I"), "the stream must not carry the method descriptor");
    }

    @Test
    void differentInstructionBodiesYieldDifferentStreams() {
        // spec: P5.6#O4 — a change to the method's instructions changes the stream (and thus the hash).
        byte[] one = runOnly("com.example.Foo", "run", Opcodes.ICONST_1);
        byte[] two = runOnly("com.example.Foo", "run", Opcodes.ICONST_2);

        assertNotEquals(InstructionStream.extract(one, "run", "()I"),
                InstructionStream.extract(two, "run", "()I"));
    }

    @Test
    void poolLayoutDoesNotAffectTheStream() {
        // spec: P5.6#I3, P5.6#O6 — a sibling string constant reorders the pool, but the run()I body is
        // byte-identical, so the extracted stream must be equal across the two class files.
        byte[] alpha = runWithSiblingString("com.example.Foo", "alpha");
        byte[] beta = runWithSiblingString("com.example.Foo", "beta-longer-constant");

        assertEquals(InstructionStream.extract(alpha, "run", "()I"),
                InstructionStream.extract(beta, "run", "()I"));
    }

    @Test
    void debugInfoDoesNotLeakIntoTheStream() {
        // spec: P5.6#O7 — line numbers, local names and comments change the debug info only; the
        // instruction stream (and hash) must not change, and must not name the method, descriptor, or
        // any local variable.
        byte[] withDebug = runWithDebug("com.example.Foo", "run", "localOne", 42);
        byte[] otherDebug = runWithDebug("com.example.Foo", "run", "localTwo", 7);

        String stream = InstructionStream.extract(withDebug, "run", "()I");

        assertFalse(stream.contains("localOne"), "local-variable names must not leak");
        assertFalse(stream.contains("run"), "the method name must not leak");
        assertFalse(stream.contains("()I"), "the descriptor must not leak");
        assertEquals(stream, InstructionStream.extract(otherDebug, "run", "()I"),
                "a line shift and local rename must leave the stream unchanged");
    }

    @Test
    void missingMethodFailsLoudlyNamingTheMethod() {
        // spec: P5.6 failure-behaviour — a method name/descriptor with no matching method fails loudly
        // naming the method, never silently yields an empty stream.
        byte[] bytes = runOnly("com.example.Foo", "run", Opcodes.ICONST_1);

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> InstructionStream.extract(bytes, "noSuchMethod", "()V"));

        assertTrue(e.getMessage().contains("noSuchMethod"),
                "the failure must name the missing method");
    }

    @Test
    void jumpTargetPositionIsPartOfTheStream() {
        // spec: P5.6#O8 — the target of a jump (and the label's position) is part of the canonical
        // stream; dropping it lets two methods with the same instruction list but a branch landing at
        // a different point collide on the hash.
        byte[] labelEarly = branchToLabel("com.example.Early", true);
        byte[] labelLate = branchToLabel("com.example.Late", false);

        assertNotEquals(InstructionStream.extract(labelEarly, "run", "()I"),
                InstructionStream.extract(labelLate, "run", "()I"));
    }

    @Test
    void tableSwitchEmitsMinMaxAndPerCaseTargets() {
        // spec: P5.6#O8 — a dense switch's min/max and each case's label target are part of the
        // canonical stream; dropping a chained append would collide two switches with the same
        // instruction list but different bounds, or lose the branch topology.
        byte[] bytes = tableSwitch("com.example.T", "run");

        String stream = InstructionStream.extract(bytes, "run", "()I");

        assertTrue(stream.contains("170 0 1 d->L0 ->L1 ->L2"),
                "the table switch emits its min/max and label targets, got: " + stream);
    }

    @Test
    void lookupSwitchEmitsKeysAndTargets() {
        // spec: P5.6#O8 — a sparse switch's keys and their label targets are part of the canonical
        // stream; dropping the key or its arrow would collide two switches that differ only in which
        // case value maps to which target.
        byte[] bytes = lookupSwitch("com.example.L", "run");

        String stream = InstructionStream.extract(bytes, "run", "()I");

        assertTrue(stream.contains("171 d->L0 1->L1 3->L2"),
                "the lookup switch emits its keys and label targets, got: " + stream);
    }

    @Test
    void tryCatchTypeIsPartOfTheStream() {
        // spec: P5.6#O9 — the exception table (catch type and handler range) is part of the canonical
        // stream; two methods with byte-identical instructions but a different caught type must not
        // collide on the content hash.
        byte[] io = tryCatch("com.example.IO", "java/io/IOException");
        byte[] ex = tryCatch("com.example.EX", "java/lang/Exception");

        assertNotEquals(InstructionStream.extract(io, "run", "()I"),
                InstructionStream.extract(ex, "run", "()I"),
                "a catch-type change must change the stream");
    }

    /** A method {@code run()I} = {@code ILOAD_0; TABLESWITCH(0..1); L1:ICONST_1; L2:ICONST_2; L0:ICONST_0}. */
    private static byte[] tableSwitch(String className, String methodName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ILOAD, 0);
        Label dflt = new Label();
        Label c0 = new Label();
        Label c1 = new Label();
        mv.visitTableSwitchInsn(0, 1, dflt, c0, c1);
        mv.visitLabel(c0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(c1);
        mv.visitInsn(Opcodes.ICONST_2);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(dflt);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A method {@code run()I} = {@code ILOAD_0; LOOKUPSWITCH(1,3); L1:ICONST_1; L2:ICONST_2; L0:ICONST_0}. */
    private static byte[] lookupSwitch(String className, String methodName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ILOAD, 0);
        Label dflt = new Label();
        Label c0 = new Label();
        Label c1 = new Label();
        mv.visitLookupSwitchInsn(dflt, new int[] {1, 3}, new Label[] {c0, c1});
        mv.visitLabel(c0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(c1);
        mv.visitInsn(Opcodes.ICONST_2);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(dflt);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A method {@code run()I} = {@code try { mayThrow(); return 0; } catch (<type>) { return 1; }}. */
    private static byte[] tryCatch(String className, String catchType) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "run", "()I", null, null);
        mv.visitCode();
        Label start = new Label();
        Label end = new Label();
        Label handler = new Label();
        mv.visitTryCatchBlock(start, end, handler, catchType);
        mv.visitLabel(start);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "com/example/Helper", "mayThrow", "()V", false);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(end);
        mv.visitLabel(handler);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
    /**
     * A method {@code run()I} = {@code ICONST_0; GOTO L; ICONST_1; IRETURN; [ICONST_2;] L: IRETURN},
     * with the label placed before ({@code labelEarly=true}) or after ({@code false}) the dead
     * {@code ICONST_2}. Both variants share the identical instruction list; only the label's position
     * in the stream differs.
     */
    private static byte[] branchToLabel(String className, boolean labelEarly) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "run", "()I", null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.ICONST_0);
        Label target = new Label();
        mv.visitJumpInsn(Opcodes.GOTO, target);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        if (labelEarly) {
            mv.visitLabel(target);
        }
        mv.visitInsn(Opcodes.ICONST_2);
        if (!labelEarly) {
            mv.visitLabel(target);
        }
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose only member is {@code methodName()I} returning {@code returnOpcode}. */
    private static byte[] runOnly(String className, String methodName, int returnOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(returnOpcode);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Like {@link #runOnly} but with a sibling method whose string constant reorders the pool. */
    private static byte[] runWithSiblingString(String className, String constant) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor run = cw.visitMethod(Opcodes.ACC_PUBLIC, "run", "()I", null, null);
        run.visitCode();
        run.visitInsn(Opcodes.ICONST_1);
        run.visitInsn(Opcodes.IRETURN);
        run.visitMaxs(1, 1);
        run.visitEnd();
        MethodVisitor sibling =
                cw.visitMethod(Opcodes.ACC_PUBLIC, "other", "()Ljava/lang/String;", null, null);
        sibling.visitCode();
        sibling.visitLdcInsn(constant);
        sibling.visitInsn(Opcodes.ARETURN);
        sibling.visitMaxs(1, 1);
        sibling.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Like {@link #runOnly} but with a line-number table and a named local variable. */
    private static byte[] runWithDebug(
            String className, String methodName, String localName, int line) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        Label start = new Label();
        Label end = new Label();
        mv.visitLabel(start);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitLabel(end);
        mv.visitLocalVariable(localName, "I", null, start, end, 1);
        mv.visitLineNumber(line, start);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}

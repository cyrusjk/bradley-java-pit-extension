/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantKey;
import bradley.pit.run.ClassPathIndex;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P5.6 bytecode keyer, derived from {@code docs/history/contracts/P5.6.md}
 * and the S1 skeleton's public API only. {@link BytecodeKeyer#apply} throws, so every test is red
 * until S5 lands it. Each test names the contract row it encodes — {@code P5.6#O<n>} or
 * {@code P5.6#I<n>} — in its {@code spec:} line.
 */
class BytecodeKeyerTest {

    private static final String FIELD_WRITES = "bradley.FIELD_WRITES";

    @Test
    void keyHashIsTheClosureHash() {
        // spec: P5.6#O1 (superseded by P6.2) — the content hash is the SHA-256 of the closure hash:
        // the enclosing method's stream folded with everything it references. A reference-free method's
        // closure is just its own stream.
        byte[] bytes = classWithRun("com.example.Foo", "run", Opcodes.ICONST_1);
        BytecodeKeyer keyer = keyer(name -> "com.example.Foo".equals(name) ? bytes : null);
        MutationDetails mutant = mutant("com.example.Foo", "run", "()I", 10);

        MutantKey key = keyer.apply(mutant);

        String closure = ClosureHash.compute(
                name -> "com.example.Foo".equals(name) ? bytes : null,
                name -> null,
                Set.of(),
                RtaPolicy.cha(),
                "com.example.Foo", "run", "()I");
        assertEquals(sha256Hex(closure), key.getMethodContentHash(),
                "the content hash is the SHA-256 of the closure hash");
        assertEquals(FIELD_WRITES, key.getOperatorId(), "operatorId comes from the mutant");
        assertEquals("pos:10#no-target", key.getDeltaSignature(),
                "a description naming no target falls back to the positional signature");
    }

    @Test
    void calleeBodyChangeChangesTheKey() {
        // spec: P6.2#O1 — M calls Bar.bar(); changing Bar.bar()'s body must change M's key, so M re-runs
        // instead of reusing a stale verdict (the dependency-closure invalidation).
        byte[] call = callClass("com.example.Foo", "run", "com.example.Bar", "bar");
        byte[] calleeBefore = classWithRun("com.example.Bar", "bar", Opcodes.ICONST_1);
        byte[] calleeAfter = classWithRun("com.example.Bar", "bar", Opcodes.ICONST_2);
        MutationDetails mutant = mutant("com.example.Foo", "run", "()I", 10);

        BytecodeKeyer before = keyer(name -> "com.example.Foo".equals(name) ? call
                : "com.example.Bar".equals(name) ? calleeBefore : null);
        BytecodeKeyer after = keyer(name -> "com.example.Foo".equals(name) ? call
                : "com.example.Bar".equals(name) ? calleeAfter : null);

        assertNotEquals(before.apply(mutant).getMethodContentHash(),
                after.apply(mutant).getMethodContentHash(), "a callee body change must change the caller's key");
    }

    @Test
    void twoMutantsInOneMethodShareTheContentHash() {
        // spec: P5.6#O2 — two mutants on different instructions of one method share the content hash and
        // differ only in operator/deltaSignature.
        byte[] bytes = classWithRun("com.example.Foo", "run", Opcodes.ICONST_1);
        BytecodeKeyer keyer = keyer(name -> bytes);
        MutationDetails first = mutant("com.example.Foo", "run", "()I", 10);
        MutationDetails second = mutant("com.example.Foo", "run", "()I", 20);

        MutantKey a = keyer.apply(first);
        MutantKey b = keyer.apply(second);

        assertEquals(a.getMethodContentHash(), b.getMethodContentHash(),
                "two mutants in one method share the content hash");
        assertEquals(a.getOperatorId(), b.getOperatorId());
        assertNotEquals(a.getDeltaSignature(), b.getDeltaSignature(),
                "they differ only in the delta signature");
    }

    @Test
    void twoMutantsInDifferentMethodsDifferInContentHash() {
        // spec: P5.6#O3 — mutants in different methods carry different content hashes.
        byte[] foo = classWithRun("com.example.Foo", "run", Opcodes.ICONST_1);
        byte[] bar = classWithRun("com.example.Bar", "run", Opcodes.ICONST_2);
        BytecodeKeyer keyer = keyer(name -> "com.example.Foo".equals(name) ? foo
                : "com.example.Bar".equals(name) ? bar : null);
        MutationDetails a = mutant("com.example.Foo", "run", "()I", 10);
        MutationDetails b = mutant("com.example.Bar", "run", "()I", 10);

        assertNotEquals(keyer.apply(a).getMethodContentHash(),
                keyer.apply(b).getMethodContentHash(), "different methods carry different content hashes");
    }

    @Test
    void changingTheInstructionsChangesTheContentHash() {
        // spec: P5.6#O4 — an instruction change between two apply calls changes the content hash.
        byte[] before = classWithRun("com.example.Foo", "run", Opcodes.ICONST_1);
        byte[] after = classWithRun("com.example.Foo", "run", Opcodes.ICONST_2);
        BytecodeKeyer beforeKeyer = keyer(name -> before);
        BytecodeKeyer afterKeyer = keyer(name -> after);
        MutationDetails mutant = mutant("com.example.Foo", "run", "()I", 10);

        assertNotEquals(beforeKeyer.apply(mutant).getMethodContentHash(),
                afterKeyer.apply(mutant).getMethodContentHash(),
                "an instruction change must change the content hash");
    }

    @Test
    void renamingTheMethodLeavesTheContentHashUnchanged() {
        // spec: P5.6#O5 — the name is address, not identity: a rename leaves the content hash
        // byte-identical.
        byte[] before = classWithRun("com.example.Foo", "run", Opcodes.ICONST_1);
        byte[] renamed = classWithRun("com.example.Foo", "renamed", Opcodes.ICONST_1);
        BytecodeKeyer beforeKeyer = keyer(name -> before);
        BytecodeKeyer afterKeyer = keyer(name -> renamed);
        MutationDetails beforeMutant = mutant("com.example.Foo", "run", "()I", 10);
        MutationDetails afterMutant = mutant("com.example.Foo", "renamed", "()I", 10);

        assertEquals(beforeKeyer.apply(beforeMutant).getMethodContentHash(),
                afterKeyer.apply(afterMutant).getMethodContentHash(),
                "a rename must leave the content hash unchanged");
    }

    @Test
    void missingClassBytesFailsLoudlyNamingTheClass() {
        // spec: P5.6 failure-behaviour — a class name with no class bytes fails loudly naming the
        // class, never silently hashes nothing.
        BytecodeKeyer keyer = keyer(name -> null);
        MutationDetails mutant = mutant("com.example.Missing", "run", "()I", 10);

        RuntimeException e = assertThrows(RuntimeException.class, () -> keyer.apply(mutant));

        assertTrue(e.getMessage().contains("com.example.Missing"),
                "the failure must name the class whose bytes are missing");
    }

    private static BytecodeKeyer keyer(Function<String, byte[]> projectClasses) {
        ClassPathIndex index = ClassPathIndex.of(projectClasses, name -> null, Set.of());
        return new BytecodeKeyer(index, new DefaultMutantIdentity());
    }

    private static MutationDetails mutant(
            String className, String methodName, String methodDesc, int instructionIndex) {
        Location location = new Location(ClassName.fromString(className), methodName, methodDesc);
        MutationIdentifier id = new MutationIdentifier(location, instructionIndex, FIELD_WRITES);
        return new MutationDetails(id, "Fixture.java", "removes the write", 42, 0);
    }

    /** A class whose only member is {@code methodName()I} returning {@code returnOpcode}. */
    private static byte[] classWithRun(String className, String methodName, int returnOpcode) {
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

    /** A class whose {@code methodName()I} = {@code return calleeOwner.calleeName()} (a static call). */
    private static byte[] callClass(
            String className, String methodName, String calleeOwner, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, calleeOwner.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("SHA-256 unavailable", e);
        }
    }
}

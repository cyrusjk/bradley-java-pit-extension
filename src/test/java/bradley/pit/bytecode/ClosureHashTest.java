/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import static bradley.pit.bytecode.ClosureHash.compute;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P6.2 dependency-closure invalidation, derived from
 * {@code docs/contracts/P6.2.md} and the S1 skeleton's public API only. {@link ClosureHash#compute}
 * throws, so every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P6.2#O<n>} or {@code P6.2#I<n>} — in its {@code spec:} line.
 */
class ClosureHashTest {

    @Test
    void calleeBodyChangeReRunsTheCaller() {
        // spec: P6.2#O1 — M calls Foo.bar(); changing only Foo.bar()'s body (M's bytecode and the
        // reference signature unchanged) must change M's key.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Foo", "bar");
        byte[] fooBefore = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);
        byte[] fooAfter = constClass("com.example.Foo", "bar", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooBefore)),
                emptyJars(), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.Foo", fooAfter)),
                emptyJars(), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a callee body change must re-run the caller");
    }

    @Test
    void transitiveCalleeChangeReRunsTheRoot() {
        // spec: P6.2#O2 — a chain A→B→C: changing only C's body (A and B unchanged) must change A's key.
        byte[] a = staticCallClass("com.example.A", "run", "com.example.B", "m");
        byte[] b = staticCallClass("com.example.B", "m", "com.example.C", "n");
        byte[] cBefore = constClass("com.example.C", "n", Opcodes.ICONST_1);
        byte[] cAfter = constClass("com.example.C", "n", Opcodes.ICONST_2);

        String before = compute(
                classes(mapOf("com.example.A", a, "com.example.B", b, "com.example.C", cBefore)),
                emptyJars(), "com.example.A", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.A", a, "com.example.B", b, "com.example.C", cAfter)),
                emptyJars(), "com.example.A", "run", "()I");

        assertNotEquals(before, after, "a transitive callee change must reach the root caller");
    }

    @Test
    void dependencyJarByteChangeReRunsTheCaller() {
        // spec: P6.2#O3 — M references Library from a dependency jar; changing the jar's content hash
        // (same class name, M unchanged) must change M's key.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Library", "foo");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar-v1")), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar-v2")), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a referenced dependency jar's content change must re-run the caller");
    }

    @Test
    void unreferencedMethodChangeReusesTheCaller() {
        // spec: P6.2#O4 — M references B.bar(); changing the unrelated B.d() (not in M's closure)
        // leaves M's key unchanged.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.B", "bar");
        byte[] bBefore = twoConstClass("com.example.B", "bar", Opcodes.ICONST_1, "d", Opcodes.ICONST_1);
        byte[] bAfter = twoConstClass("com.example.B", "bar", Opcodes.ICONST_1, "d", Opcodes.ICONST_2);

        String before = compute(classes(mapOf("com.example.M", m, "com.example.B", bBefore)),
                emptyJars(), "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m, "com.example.B", bAfter)),
                emptyJars(), "com.example.M", "run", "()I");

        assertEquals(before, after, "an unreferenced method change must not invalidate the caller");
    }

    @Test
    void callerReRunsButUnreferencedSiblingReuses() {
        // spec: P6.2#O5 — m1 calls B.bar(), m2 does not; changing B.bar()'s body re-runs m1 but reuses m2.
        byte[] c = callAndConstClass(
                "com.example.C", "m1", "com.example.B", "bar", "m2", Opcodes.ICONST_1);
        byte[] bBefore = constClass("com.example.B", "bar", Opcodes.ICONST_1);
        byte[] bAfter = constClass("com.example.B", "bar", Opcodes.ICONST_2);

        Function<String, byte[]> before = classes(mapOf("com.example.C", c, "com.example.B", bBefore));
        Function<String, byte[]> after = classes(mapOf("com.example.C", c, "com.example.B", bAfter));
        Function<String, String> jars = emptyJars();

        assertNotEquals(compute(before, jars, "com.example.C", "m1", "()I"),
                compute(after, jars, "com.example.C", "m1", "()I"),
                "the referencing method must re-run");
        assertEquals(compute(before, jars, "com.example.C", "m2", "()I"),
                compute(after, jars, "com.example.C", "m2", "()I"),
                "the unreferenced sibling must be reused");
    }

    @Test
    void dependencyJarTransitiveChangeReusesTheCaller() {
        // spec: P6.2#O6 — M calls Library.foo() (a dependency jar); Guava (Library's own dependency)
        // changes while Library's jar hash is unchanged, so M is still reused — the jar is a leaf.
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Library", "foo");

        String before = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar", "com.example.Guava", "guava-v1")),
                "com.example.M", "run", "()I");
        String after = compute(classes(mapOf("com.example.M", m)),
                jars(mapOf("com.example.Library", "libjar", "com.example.Guava", "guava-v2")),
                "com.example.M", "run", "()I");

        assertEquals(before, after, "a dependency jar's own transitive change must not invalidate the caller");
    }

    @Test
    void mutualRecursionInvalidatesSymmetrically() {
        // spec: P6.2#O7 — A.a() and B.b() reference each other; changing B.b()'s body must re-run both
        // (symmetric invalidation), and the walk must terminate rather than loop forever.
        byte[] a = staticCallClass("com.example.A", "a", "com.example.B", "b");
        byte[] bBefore = mutualCallClass("com.example.B", "b", "com.example.A", "a", Opcodes.ICONST_0);
        byte[] bAfter = mutualCallClass("com.example.B", "b", "com.example.A", "a", Opcodes.ICONST_1);

        Function<String, byte[]> before = classes(mapOf("com.example.A", a, "com.example.B", bBefore));
        Function<String, byte[]> after = classes(mapOf("com.example.A", a, "com.example.B", bAfter));
        Function<String, String> jars = emptyJars();

        assertNotEquals(compute(before, jars, "com.example.A", "a", "()I"),
                compute(after, jars, "com.example.A", "a", "()I"),
                "a cycle member change must invalidate the other member");
        assertNotEquals(compute(before, jars, "com.example.B", "b", "()I"),
                compute(after, jars, "com.example.B", "b", "()I"),
                "the changed cycle member itself must re-run");
    }

    @Test
    void instantiatedSubtypeBodyChangeReRunsTheCaller() {
        // spec: P6.2#O8 — M instantiates only ArrayListImpl and calls List.sort(); changing
        // ArrayListImpl.sort()'s body must re-run M (RTA folds in the instantiated subtype's content).
        byte[] list = interfaceClass("com.example.List");
        byte[] arrayBefore = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] arrayAfter = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] linked = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", arrayBefore, "com.example.LinkedListImpl", linked)),
                emptyJars(), "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", arrayAfter, "com.example.LinkedListImpl", linked)),
                emptyJars(), "com.example.M", "run", "()I");

        assertNotEquals(before, after, "a change to the instantiated subtype's body must re-run the caller");
    }

    @Test
    void uninstantiatedSubtypeBodyChangeReusesTheCaller() {
        // spec: P6.2#O9 — only ArrayListImpl is instantiated; changing the uninstantiated
        // LinkedListImpl.sort()'s body must leave M's key unchanged.
        byte[] list = interfaceClass("com.example.List");
        byte[] array = implClass("com.example.ArrayListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedBefore = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_1);
        byte[] linkedAfter = implClass("com.example.LinkedListImpl", "com.example.List", Opcodes.ICONST_2);
        byte[] m = instantiateAndCallClass(
                "com.example.M", "run", "com.example.ArrayListImpl", "com.example.List");

        String before = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedBefore)),
                emptyJars(), "com.example.M", "run", "()I");
        String after = compute(
                classes(mapOf("com.example.M", m, "com.example.List", list,
                        "com.example.ArrayListImpl", array, "com.example.LinkedListImpl", linkedAfter)),
                emptyJars(), "com.example.M", "run", "()I");

        assertEquals(before, after, "a change to an uninstantiated subtype must not invalidate the caller");
    }

    @Test
    void computeIsDeterministic() {
        // spec: P6.2#I6 — two runs over identical inputs produce identical keys (order-independence).
        byte[] m = staticCallClass("com.example.M", "run", "com.example.Foo", "bar");
        byte[] foo = constClass("com.example.Foo", "bar", Opcodes.ICONST_1);

        Function<String, byte[]> classes = classes(mapOf("com.example.M", m, "com.example.Foo", foo));
        Function<String, String> jars = emptyJars();

        assertEquals(compute(classes, jars, "com.example.M", "run", "()I"),
                compute(classes, jars, "com.example.M", "run", "()I"),
                "identical inputs must yield identical keys");
    }

    // ---- helpers ----

    private static Function<String, byte[]> classes(Map<String, byte[]> byName) {
        return byName::get; // null for any unseeded (non-project) name
    }

    private static Function<String, String> jars(Map<String, String> byClass) {
        return byClass::get; // null for any unplaceable name
    }

    private static Function<String, String> emptyJars() {
        return jars(new HashMap<>());
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<String, V> mapOf(Object... entries) {
        Map<String, V> m = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            m.put((String) entries[i], (V) entries[i + 1]);
        }
        return m;
    }

    /** A class whose only member is {@code methodName()I} returning {@code opcode}. */
    private static byte[] constClass(String className, String methodName, int opcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitConst(cw, methodName, opcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose only member is {@code methodName()I} = {@code return calleeOwner.calleeName()}. */
    private static byte[] staticCallClass(
            String className, String methodName, String calleeOwner, String calleeName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitStaticCall(cw, methodName, calleeOwner, calleeName);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class with two {@code ()I} methods, each returning a constant. */
    private static byte[] twoConstClass(
            String className, String nameA, int opcodeA, String nameB, int opcodeB) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitConst(cw, nameA, opcodeA);
        emitConst(cw, nameB, opcodeB);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code callMethod()I} invokes a static callee and {@code constMethod()I} returns a constant. */
    private static byte[] callAndConstClass(
            String className, String callMethod, String calleeOwner, String calleeName,
            String constMethod, int constOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        emitStaticCall(cw, callMethod, calleeOwner, calleeName);
        emitConst(cw, constMethod, constOpcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code ICONST deadConst; POP; return calleeOwner.calleeName()},
     * keeping a mutual reference while making the body vary with {@code deadConst}. */
    private static byte[] mutualCallClass(
            String className, String methodName, String calleeOwner, String calleeName, int deadConst) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(deadConst);
        mv.visitInsn(Opcodes.POP);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, calleeOwner.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** An interface declaring an abstract {@code sort()I}. */
    private static byte[] interfaceClass(String className) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_INTERFACE,
                className.replace('.', '/'), null, "java/lang/Object", null);
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "sort", "()I", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class implementing {@code interfaceName}, with {@code sort()I} returning {@code sortOpcode}. */
    private static byte[] implClass(String className, String interfaceName, int sortOpcode) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", new String[] { interfaceName.replace('.', '/') });
        MethodVisitor ctor = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        ctor.visitCode();
        ctor.visitVarInsn(Opcodes.ALOAD, 0);
        ctor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        ctor.visitInsn(Opcodes.RETURN);
        ctor.visitMaxs(1, 1);
        ctor.visitEnd();
        emitConst(cw, "sort", sortOpcode);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** A class whose {@code methodName()I} = {@code new implOwner(); return ((Interface) it).sort()}. */
    private static byte[] instantiateAndCallClass(
            String className, String methodName, String implOwner, String interfaceOwner) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitTypeInsn(Opcodes.NEW, implOwner.replace('.', '/'));
        mv.visitInsn(Opcodes.DUP);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, implOwner.replace('.', '/'), "<init>", "()V", false);
        mv.visitMethodInsn(Opcodes.INVOKEINTERFACE, interfaceOwner.replace('.', '/'), "sort", "()I", true);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(2, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void emitConst(ClassWriter cw, String methodName, int opcode) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitInsn(opcode);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }

    private static void emitStaticCall(
            ClassWriter cw, String methodName, String calleeOwner, String calleeName) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()I", null, null);
        mv.visitCode();
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, calleeOwner.replace('.', '/'), calleeName, "()I", false);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
    }
}

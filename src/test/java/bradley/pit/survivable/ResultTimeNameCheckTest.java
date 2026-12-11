/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Unit tests for the result-time name-check dispatch (contract P7.2): a swept class is skipped —
 * the startup sweep owns its names (P7.2#I6, every test's names pass exactly one check) — and an
 * unswept class is checked against the universe (P7.2#O7). Mirrors MutatorNameValidationTest's
 * bytecode fixtures.
 */
class ResultTimeNameCheckTest {

    private static final Set<String> UNIVERSE = Set.of("OP_A", "OP_B");

    @Test
    void sweptClassIsSkippedEvenWithAnImproperName() {
        // spec: P7.2#I6 — the startup sweep owns a swept class's names; the backup does not
        // re-check it, so every executed test's names pass exactly one validation check.
        byte[] bytes = classWithSurvivable("com/example/Swept", "sweptMethod", "BAD_NAME");
        ResultTimeNameCheck check =
                new ResultTimeNameCheck(Set.of("com.example.Swept"), UNIVERSE, className -> bytes);
        assertDoesNotThrow(() -> check.check(identifier("com.example.Swept", "sweptMethod")));
    }

    @Test
    void unsweptClassWithValidNamesPasses() {
        // spec: P7.2#O7 — a legitimate suite-style run from an unswept class with valid names
        // passes the backup silently.
        byte[] bytes = classWithSurvivable("com/example/Suite", "suiteMethod", "OP_A");
        ResultTimeNameCheck check = new ResultTimeNameCheck(Set.of(), UNIVERSE, className -> bytes);
        assertDoesNotThrow(() -> check.check(identifier("com.example.Suite", "suiteMethod")));
    }

    @Test
    void unsweptClassWithImproperNameThrowsNamingIt() {
        // spec: P7.2#O7 — an unswept class with an improper name fails at result time with a
        // clear exception naming class, method, name and valid set.
        byte[] bytes = classWithSurvivable("com/example/Suite", "suiteMethod", "NOT_REAL");
        ResultTimeNameCheck check = new ResultTimeNameCheck(Set.of(), UNIVERSE, className -> bytes);
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> check.check(identifier("com.example.Suite", "suiteMethod")));
        assertTrue(error.getMessage().contains("NOT_REAL"), "names the improper name");
        assertTrue(error.getMessage().contains("suiteMethod"), "names the method");
        assertTrue(error.getMessage().contains("Suite"), "names the class");
        assertTrue(error.getMessage().contains("OP_A"), "names the valid set");
    }

    private static String identifier(String className, String methodName) {
        return className + ".[engine:junit]/[class:" + className + "]/[method:" + methodName + "()]";
    }

    /** A class whose {@code methodName} carries {@code @Survivable(mutators={operators})}. */
    private static byte[] classWithSurvivable(
            String internalName, String methodName, String... operators) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation("Lbradley/annotations/Survivable;", false);
        AnnotationVisitor arr = ann.visitArray("mutators");
        for (String operator : operators) {
            arr.visit("mutators", operator);
        }
        arr.visitEnd();
        ann.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for P7.2's mutator-name validation (obligations O6 and O7), derived from
 * {@code docs/history/contracts/P7.2.md} Surface/Invariants/Obligations only. The startup sweep and the
 * result-time backup do not exist yet, so this class is expected to be red (it does not compile)
 * until S5 lands the feature.
 *
 * <p>The contract pins the observable — one aggregated error at startup, a clear exception at
 * result time, each naming the element/class/method/name and the valid set — but not the checking
 * type or its signatures, so the tests assume a {@code MutatorNameValidator} in this package with
 * two static entry points: {@code sweepNames(Map<String, byte[]> testClasses, Set<String>
 * validOperators)} for the startup pass and {@code checkAtResultTime(String className, String
 * methodName, byte[] testClassBytes, Set<String> validOperators)} for the result-time backup. The
 * thrown type is asserted as {@link RuntimeException}: the contract says "one error"/"a clear
 * exception" without pinning a subclass, and the repo convention for invalid input is unchecked.
 *
 * <p>Run-level observables — "before any mutation work" ordering and the non-zero run exit — are
 * not reachable from this unit harness; they are reported as findings alongside the tests, not
 * asserted here.
 */
class MutatorNameValidationTest {

    private static final Set<String> UNIVERSE = Set.of("OP_A", "OP_B");

    @Test
    void sweepNamesEveryImproperNameInOneError() {
        // spec: P7.2#O6 — two supplied test classes each carry an improper mutator name: the run
        // fails before mutation work with ONE error naming both locations (element, name, valid
        // set). The trap — failing on the first improper name only, so the author finds the second
        // by re-running — is caught by requiring both names in the single thrown error.
        byte[] first = classWithSurvivable("com/example/SweepA", "sweepBadA", "BAD_NAME_A");
        byte[] second = classWithSurvivable("com/example/SweepB", "sweepBadB", "BAD_NAME_B");
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> MutatorNameValidator.sweepNames(
                        Map.of("com.example.SweepA", first, "com.example.SweepB", second),
                        UNIVERSE));
        String message = error.getMessage();
        assertTrue(message.contains("BAD_NAME_A"), "the single error names the first bad name");
        assertTrue(message.contains("BAD_NAME_B"),
                "the single error names the second bad name, not just the first");
        assertTrue(message.contains("sweepBadA"), "the error names the first element");
        assertTrue(message.contains("sweepBadB"), "the error names the second element");
        assertTrue(message.contains("OP_A") && message.contains("OP_B"),
                "the error names the valid set");
    }

    @Test
    void sweepPassesWhenEveryNameIsInTheUniverse() {
        // spec: P7.2#O6 — the sweep's failure condition is an improper name: supplied test classes
        // whose @Survivable names are all in the run's operator universe pass without error.
        byte[] ok = classWithSurvivable("com/example/SweepOk", "sweepFine", "OP_A", "OP_B");
        assertDoesNotThrow(() -> MutatorNameValidator.sweepNames(
                Map.of("com.example.SweepOk", ok), UNIVERSE));
    }

    @Test
    void resultTimeBackupPassesUnsweptClassesWithValidNames() {
        // spec: P7.2#O7 — a suite-style run in which tests execute from classes the sweep did not
        // cover, with valid names, passes silently: the backup throws on names, never on unswept
        // membership (the contract's trap — a legitimate suite/nested run with valid names fails).
        byte[] unswept = classWithSurvivable("com/example/SuiteRef", "inheritedTest", "OP_A");
        assertDoesNotThrow(() -> MutatorNameValidator.checkAtResultTime(
                "com.example.SuiteRef", "inheritedTest", unswept, UNIVERSE));
    }

    @Test
    void resultTimeBackupThrowsNamingClassMethodAndValidSet() {
        // spec: P7.2#O7 — the same run with one bad name from an unswept class fails at result
        // time with a clear exception naming class, method, name, valid set. "The run fails"/
        // non-zero exit is an e2e observable; the unit observable is the thrown exception and its
        // message.
        byte[] unswept =
                classWithSurvivable("com/example/SuiteRef", "inheritedTest", "NOT_A_REAL_OP");
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> MutatorNameValidator.checkAtResultTime(
                        "com.example.SuiteRef", "inheritedTest", unswept, UNIVERSE));
        String message = error.getMessage();
        assertTrue(message.contains("NOT_A_REAL_OP"), "names the improper mutator name");
        assertTrue(message.contains("inheritedTest"), "names the method");
        assertTrue(message.contains("SuiteRef"), "names the class");
        assertTrue(message.contains("OP_A") && message.contains("OP_B"),
                "names the valid set");
    }

    // --- synthetic bytecode (mirrors StakeResolverTest) -----------------------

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
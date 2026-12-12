/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.Disposition;
import bradley.pit.annotation.ScannedClass;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * The {@code @Survivable} handler's slice of the pipeline: {@code effective} resolves a test
 * method's declaration (method-over-class plus the empty/omitted convention), and {@code decide}
 * emits the acknowledgement effect when an owning test's scope covers the operator. The effect is
 * the fact; the exclusion conclusion is derived downstream (decisions.md, 2026-12-11).
 */
class SurvivableHandlerTest {

    private final SurvivableHandler handler = new SurvivableHandler();

    // --- effective: method-over-class + the empty/omitted convention ----------------

    @Test
    void effectiveMethodOverridesClass() {
        // spec: P7.2 Surface — the annotation lives on test methods and classes; a method's
        // @Survivable overrides its class's (method-over-class).
        ScannedClass scanned = scan(classWithClassAndMethodSurvivable("m", "OP_CLASS", "OP_METHOD"));
        SurvivableDeclaration declaration = handler.effective(scanned, "com.example.T", "m", null);
        assertNotNull(declaration, "the method's annotation wins over the class's");
        assertEquals(Set.of("OP_METHOD"), declaration.getMutators());
    }

    @Test
    void effectiveListedReturnsTheDeclaredOperators() {
        // spec: P7.2#O1 — the listed form declares exactly the operators it names.
        ScannedClass scanned = scan(classWithListedSurvivable("m", "OP_A", "OP_B"));
        SurvivableDeclaration declaration = handler.effective(scanned, "com.example.T", "m", null);
        assertNotNull(declaration);
        assertTrue(declaration.getMutatorsSeen());
        assertEquals(Set.of("OP_A", "OP_B"), declaration.getMutators());
    }

    @Test
    void effectiveOmittedIsBlanket() {
        // spec: P7.2#O2 — omitted mutators is the blanket form: every operator.
        ScannedClass scanned = scan(classWithOmittedSurvivable("m"));
        SurvivableDeclaration declaration = handler.effective(scanned, "com.example.T", "m", null);
        assertNotNull(declaration);
        assertFalse(declaration.getMutatorsSeen(), "omitted mutators is the blanket form");
    }

    @Test
    void effectiveExplicitEmptyIsAbsent() {
        // spec: P7.2#O3 — an explicit-empty array is inert, treated as absent.
        ScannedClass scanned = scan(classWithEmptySurvivable("m"));
        assertNull(handler.effective(scanned, "com.example.T", "m", null), "explicit-empty is treated as absent");
    }

    @Test
    void effectiveAbsentIsNull() {
        // spec: P7.2#I2 — no annotation acknowledges nothing; the default is inert.
        ScannedClass scanned = scan(classWithoutSurvivable("m"));
        assertNull(handler.effective(scanned, "com.example.T", "m", null));
    }

    // --- decide: the acknowledgement effect is the fact, scoped to the operator -----

    @Test
    void decideEmitsAcknowledgementForBlanketAnyOperator() {
        // spec: P7.2#O2 — the blanket form acknowledges any operator.
        Disposition disposition = new Disposition();
        handler.decide(List.of(new SurvivableDeclaration(false, Set.of())), "OP_ANY", disposition);
        assertEquals(1, disposition.of(SurvivableAcknowledgement.class).size());
    }

    @Test
    void decideEmitsAcknowledgementWhenListedCovers() {
        // spec: P7.2#O1 — a listed operator's result is acknowledged.
        Disposition disposition = new Disposition();
        handler.decide(List.of(new SurvivableDeclaration(true, Set.of("OP_B"))), "OP_B", disposition);
        assertEquals(1, disposition.of(SurvivableAcknowledgement.class).size());
    }

    @Test
    void decideSilentWhenListedDoesNotCover() {
        // spec: P7.2#O1 — an unlisted operator is not acknowledged.
        Disposition disposition = new Disposition();
        handler.decide(List.of(new SurvivableDeclaration(true, Set.of("OP_B"))), "OP_A", disposition);
        assertTrue(disposition.of(SurvivableAcknowledgement.class).isEmpty());
    }

    @Test
    void decideMatchesBareOperatorName() {
        // spec: P7.2#O1 — a listed bare operator name matches its qualified form.
        Disposition disposition = new Disposition();
        handler.decide(
                List.of(new SurvivableDeclaration(true, Set.of("SWAP_PARAMS"))),
                "org.pitest.mutationtest.engine.gregor.mutators.SWAP_PARAMS",
                disposition);
        assertEquals(1, disposition.of(SurvivableAcknowledgement.class).size());
    }

    // --- synthetic bytecode (mirrors SurvivableResolverTest) ------------------------

    private static final String SURVIVABLE_DESCRIPTOR = "Lbradley/annotations/Survivable;";

    private ScannedClass scan(byte[] bytes) {
        return AnnotationScanner.of(handler.reader()).scan(bytes);
    }

    /** The class carries {@code @Survivable(mutators={classOp})} and the method {@code @Survivable(mutators={methodOp})}. */
    private static byte[] classWithClassAndMethodSurvivable(
            String methodName, String classOp, String methodOp) {
        ClassWriter cw = newClass("com/example/SH");
        AnnotationVisitor classAnn = cw.visitAnnotation(SURVIVABLE_DESCRIPTOR, false);
        AnnotationVisitor classArr = classAnn.visitArray("mutators");
        classArr.visit("mutators", classOp);
        classArr.visitEnd();
        classAnn.visitEnd();
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation(SURVIVABLE_DESCRIPTOR, false);
        AnnotationVisitor arr = ann.visitArray("mutators");
        arr.visit("mutators", methodOp);
        arr.visitEnd();
        ann.visitEnd();
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** The method carries {@code @Survivable(mutators={operators})}. */
    private static byte[] classWithListedSurvivable(String methodName, String... operators) {
        ClassWriter cw = newClass("com/example/SL");
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation(SURVIVABLE_DESCRIPTOR, false);
        AnnotationVisitor arr = ann.visitArray("mutators");
        for (String operator : operators) {
            arr.visit("mutators", operator);
        }
        arr.visitEnd();
        ann.visitEnd();
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** The method carries {@code @Survivable} with mutators omitted (the blanket form). */
    private static byte[] classWithOmittedSurvivable(String methodName) {
        ClassWriter cw = newClass("com/example/SO");
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation(SURVIVABLE_DESCRIPTOR, false);
        ann.visitEnd();
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** The method carries {@code @Survivable(mutators={})} — explicitly empty. */
    private static byte[] classWithEmptySurvivable(String methodName) {
        ClassWriter cw = newClass("com/example/SE");
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        AnnotationVisitor ann = m.visitAnnotation(SURVIVABLE_DESCRIPTOR, false);
        ann.visitArray("mutators").visitEnd();
        ann.visitEnd();
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** The method carries no {@code @Survivable} at all. */
    private static byte[] classWithoutSurvivable(String methodName) {
        ClassWriter cw = newClass("com/example/SN");
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null);
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static ClassWriter newClass(String internalName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        return cw;
    }

    private static void endMethod(MethodVisitor m) {
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }
}
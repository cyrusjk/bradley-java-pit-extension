/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.stake.StakeDeclaration;
import bradley.pit.stake.StakeReader;
import bradley.pit.survivable.SurvivableDeclaration;
import bradley.pit.survivable.SurvivableReader;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * The shared scan's contract: one pass over a test class's bytecode finds every registered
 * annotation occurrence, per element, with its members' presence intact. The stake and survivable
 * resolvers pin the interpretation (method-over-class, empty/omitted, warnings); this class pins
 * the fact layer beneath them.
 */
class AnnotationScannerTest {

    private static final AnnotationScanner SCANNER =
            AnnotationScanner.of(new StakeReader(), new SurvivableReader());

    @Test
    void scansClassAndMethodDeclarationsPerElement() {
        // spec: P7.1#O6 — class-level and method-level declarations are both discovered, and a
        // method's declaration is held under its own element (method-over-class is the resolver's
        // job, not the scan's).
        ScannedClass scanned = SCANNER.scan(classWithAnnotations());
        StakeDeclaration classStake = scanned.classLevel(StakeDeclaration.class);
        assertNotNull(classStake);
        assertEquals(StakeLevel.CRITICAL, classStake.getLevel());

        MethodDeclaration m = method(scanned, "m");
        assertNotNull(m.declaration(StakeDeclaration.class));
        assertEquals(StakeLevel.IGNORABLE, m.declaration(StakeDeclaration.class).getLevel());
        assertNotNull(m.declaration(SurvivableDeclaration.class));
        assertEquals(java.util.Set.of("OP_A"),
                m.declaration(SurvivableDeclaration.class).getMutators());

        // A method with no annotation of its own carries no declaration (falls to the class stake).
        assertNull(method(scanned, "plain").declaration(StakeDeclaration.class));
    }

    @Test
    void preservesOmittedVersusExplicitlyEmptyMutators() {
        // spec: P7.1#O11 — the scan preserves the bytecode-visible distinction: an omitted
        // mutators member never fires, an explicitly empty array is an empty seen member. The
        // resolver is what turns the two into blanket vs inert.
        ScannedClass scanned = SCANNER.scan(classWithAnnotations());

        StakeDeclaration omitted = method(scanned, "omitted").declaration(StakeDeclaration.class);
        assertFalse(omitted.getMutatorsSeen(), "an omitted member is never visited");
        assertTrue(omitted.getMutators().isEmpty());

        StakeDeclaration empty = method(scanned, "empty").declaration(StakeDeclaration.class);
        assertTrue(empty.getMutatorsSeen(), "an explicitly empty array is a seen member");
        assertTrue(empty.getExplicitlyEmpty());

        StakeDeclaration listed = method(scanned, "listed").declaration(StakeDeclaration.class);
        assertEquals(java.util.Set.of("OP_A"), listed.getMutators());
    }

    @Test
    void scansSurvivableIndependentOfStake() {
        // spec: P7.2#O1 — @Survivable is read into its own declaration type alongside @Stake, so a
        // test may carry both without either overwriting the other.
        ScannedClass scanned = SCANNER.scan(classWithAnnotations());
        MethodDeclaration m = method(scanned, "m");
        assertNotNull(m.declaration(StakeDeclaration.class));
        assertNotNull(m.declaration(SurvivableDeclaration.class));
    }

    @Test
    void ignoresUnregisteredAnnotations() {
        // spec: P7.1#O6 — only registered Bradley annotations are read; a JUnit or JDK annotation
        // on a test class contributes nothing to the scan.
        ScannedClass scanned = SCANNER.scan(classWithForeignAnnotation());
        assertNull(scanned.classLevel(StakeDeclaration.class));
        assertNull(scanned.classLevel(SurvivableDeclaration.class));
        assertNull(method(scanned, "m").declaration(StakeDeclaration.class));
    }

    @Test
    void nullBytesYieldAnEmptyScan() {
        // spec: P7.1#O9 — a test class whose bytecode cannot be read contributes no declaration
        // and no failure, matching the reader's absent-class fallback.
        ScannedClass scanned = SCANNER.scan(null);
        assertNull(scanned.classLevel(StakeDeclaration.class));
        assertTrue(scanned.getMethods().isEmpty());
    }

    private static MethodDeclaration method(ScannedClass scanned, String name) {
        return scanned.getMethods().stream()
                .filter(method -> name.equals(method.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no method " + name));
    }

    /**
     * Builds {@code com/example/C}: class-level {@code @Stake(CRITICAL)}; method {@code m()} with
     * {@code @Stake(IGNORABLE)} and {@code @Survivable(mutators={"OP_A"})}; {@code omitted()} with
     * {@code @Stake} (no mutators member); {@code empty()} with {@code @Stake(mutators={})};
     * {@code listed()} with {@code @Stake(mutators={"OP_A"})}; {@code plain()} with none.
     */
    private static byte[] classWithAnnotations() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/C", null, "java/lang/Object", null);
        AnnotationVisitor ca = cw.visitAnnotation("Lbradley/annotations/Stake;", false);
        ca.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        ca.visitEnd();

        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor ms = m.visitAnnotation("Lbradley/annotations/Stake;", false);
        ms.visitEnum("level", "Lbradley/annotations/StakeLevel;", "IGNORABLE");
        ms.visitEnd();
        AnnotationVisitor msur = m.visitAnnotation("Lbradley/annotations/Survivable;", false);
        AnnotationVisitor msurArr = msur.visitArray("mutators");
        msurArr.visit("mutators", "OP_A");
        msurArr.visitEnd();
        msur.visitEnd();
        endMethod(m);

        MethodVisitor omitted = cw.visitMethod(Opcodes.ACC_PUBLIC, "omitted", "()V", null, null);
        AnnotationVisitor os = omitted.visitAnnotation("Lbradley/annotations/Stake;", false);
        os.visitEnd();
        endMethod(omitted);

        MethodVisitor empty = cw.visitMethod(Opcodes.ACC_PUBLIC, "empty", "()V", null, null);
        AnnotationVisitor es = empty.visitAnnotation("Lbradley/annotations/Stake;", false);
        es.visitArray("mutators").visitEnd();
        es.visitEnd();
        endMethod(empty);

        MethodVisitor listed = cw.visitMethod(Opcodes.ACC_PUBLIC, "listed", "()V", null, null);
        AnnotationVisitor ls = listed.visitAnnotation("Lbradley/annotations/Stake;", false);
        AnnotationVisitor lsArr = ls.visitArray("mutators");
        lsArr.visit("mutators", "OP_A");
        lsArr.visitEnd();
        ls.visitEnd();
        endMethod(listed);

        MethodVisitor plain = cw.visitMethod(Opcodes.ACC_PUBLIC, "plain", "()V", null, null);
        endMethod(plain);

        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Builds {@code com/example/F} with only a JUnit {@code @Test} on {@code m()}. */
    private static byte[] classWithForeignAnnotation() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/F", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        m.visitAnnotation("Lorg/junit/jupiter/api/Test;", false).visitEnd();
        endMethod(m);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void endMethod(MethodVisitor m) {
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }
}

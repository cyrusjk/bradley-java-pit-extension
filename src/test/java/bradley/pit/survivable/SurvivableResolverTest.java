/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the {@code @Survivable} acknowledgement surface (contract P7.2),
 * derived from {@code docs/history/contracts/P7.2.md} Surface/Invariants/Obligations only. The annotation,
 * the totals exclusion and the mutator-name validation do not exist yet, so this class is expected
 * to be red (it does not compile) until S5 lands the feature.
 *
 * <p>The contract names the annotation and the observable behaviour but not the reading seam's
 * types, so the tests assume the reader mirrored from the shipped {@code @Stake} reader
 * ({@code bradley.pit.stake.StakeResolver}): {@code SurvivableResolver.excludedFromTotals} reads
 * the {@code @Survivable} carried by a test element and reports whether a mutant result for the
 * given operator leaves the run's totals. Omitted {@code mutators} is the blanket form (every
 * operator); an explicitly empty array is inert; a listed array covers only its names. The assumed
 * seam (and the run-level observables this harness cannot reach) are reported as findings alongside
 * the tests, not hidden inside them.
 */
class SurvivableResolverTest {

    @Test
    void listedScopeExcludesOnlyTheListedOperator() {
        // spec: P7.2#O1 — a test @Survivable(mutators={"OP_A"}) with OP_A and OP_B mutants both
        // surviving under it: only the listed operator's result leaves the totals; the unlisted
        // operator counts exactly as if the annotation did not exist.
        byte[] bytes = classWithListedSurvivable("m", "OP_A");
        assertTrue(SurvivableResolver.excludedFromTotals(bytes, "m", "OP_A"),
                "the listed operator's survivor leaves the totals");
        assertFalse(SurvivableResolver.excludedFromTotals(bytes, "m", "OP_B"),
                "the unlisted operator's survivor counts as if unannotated");
    }

    @Test
    void omittedScopeIsBlanketWhileUnannotatedIsNot() {
        // spec: P7.2#O2 — @Survivable with mutators omitted is the blanket form: a survivor under
        // it leaves the totals, while the same survivor under an unannotated test counts.
        byte[] annotated = classWithOmittedSurvivable("m");
        byte[] plain = classWithoutSurvivable("m");
        assertTrue(SurvivableResolver.excludedFromTotals(annotated, "m", "OP_A"),
                "the blanket acknowledgement excludes the survivor");
        assertFalse(SurvivableResolver.excludedFromTotals(plain, "m", "OP_A"),
                "the unannotated survivor counts");
    }

    @Test
    void explicitEmptyScopeIsInertWhileOmittedExcludes() {
        // spec: P7.2#O3 — @Survivable(mutators={}) is explicitly empty, so it is inert and the
        // survivor counts in the totals. The same survivor under the omitted (blanket) form is
        // excluded, so the two forms give different totals.
        byte[] empty = classWithEmptySurvivable("m");
        byte[] omitted = classWithOmittedSurvivable("m");
        assertFalse(SurvivableResolver.excludedFromTotals(empty, "m", "OP_A"),
                "explicit-empty is inert: the survivor counts in the totals");
        assertTrue(SurvivableResolver.excludedFromTotals(omitted, "m", "OP_A"),
                "omitted is the blanket form: the survivor leaves the totals");
    }

    @Test
    void inScopeKillLeavesTotalsLikeInScopeSurvival() {
        // spec: P7.2#O4 — a mutant under an in-scope annotation is KILLED: the kill leaves the
        // totals. Exclusion is a verdict-free pure function of operator scope (P7.2#I3), so the
        // unit-level observable is the same scope rule; the run-level half of O4 ("a kill never
        // fails the run") is an e2e observable, reported as a finding, not asserted here.
        byte[] bytes = classWithListedSurvivable("m", "OP_A");
        assertTrue(SurvivableResolver.excludedFromTotals(bytes, "m", "OP_A"),
                "the killed in-scope mutant's result leaves the totals");
        assertFalse(SurvivableResolver.excludedFromTotals(bytes, "m", "OP_B"),
                "an unlisted operator's kill counts as if unannotated");
    }

    @Test
    void inScopeTimeoutLeavesTotalsWithoutEscalating() {
        // spec: P7.2#O5 — a mutant under an in-scope annotation TIMES_OUT: it leaves the totals
        // and the annotation side does not escalate over it. The unit-level observables are the
        // same verdict-free scope rule plus "the query never throws"; the run-level halves (exit
        // unaffected, never a regression finding) are e2e observables, reported as findings.
        byte[] bytes = classWithListedSurvivable("m", "OP_A");
        boolean excluded = assertDoesNotThrow(
                () -> SurvivableResolver.excludedFromTotals(bytes, "m", "OP_A"));
        assertTrue(excluded, "the in-scope timeout's result leaves the totals");
    }

    @Test
    void explicitEmptyScopeWarnsNamingTheElementWhileOmittedDoesNot() {
        // spec: P7.2#O8 — an explicit-empty @Survivable logs a warning naming the element (warn
        // only: the call proceeds and the annotation stays inert). The omitted form logs nothing.
        byte[] empty = classWithEmptySurvivable("warnedMethod");
        byte[] omitted = classWithOmittedSurvivable("warnedMethod");
        List<LogRecord> emptyWarnings = captureWarnings(() -> {
            SurvivableResolver.excludedFromTotals(empty, "warnedMethod", "OP_A");
        });
        List<LogRecord> omittedWarnings = captureWarnings(() -> {
            SurvivableResolver.excludedFromTotals(omitted, "warnedMethod", "OP_A");
        });
        assertEquals(1, emptyWarnings.size(), "the explicit-empty form warns exactly once");
        assertTrue(emptyWarnings.get(0).getMessage().contains("warnedMethod"),
                "the warning names the element");
        assertTrue(omittedWarnings.isEmpty(), "the omitted (blanket) form does not warn");
    }

    // --- synthetic bytecode (mirrors StakeResolverTest) -----------------------

    private static final String SURVIVABLE_DESCRIPTOR = "Lbradley/annotations/Survivable;";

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

    /**
     * Runs {@code body} with WARNING records captured. Captured from the root logger: the contract
     * pins "a warning is logged naming the element", not the logger's name, so the logger identity
     * stays an implementation detail.
     */
    private static List<LogRecord> captureWarnings(Runnable body) {
        Logger log = Logger.getLogger("");
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (Level.WARNING.equals(record.getLevel())) {
                    records.add(record);
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        log.addHandler(handler);
        try {
            body.run();
        } finally {
            log.removeHandler(handler);
        }
        return records;
    }
}
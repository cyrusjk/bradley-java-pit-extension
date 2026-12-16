/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
 * Blind acceptance tests for the {@link StakeResolver} surface (contract P7.1). Each test encodes
 * one obligation or invariant row from {@code docs/history/contracts/P7.1.md}; the methods under test are
 * currently throwing skeletons, so the whole class is expected to be red until S5 lands.
 */
class StakeResolverTest {

    // --- resolve() -----------------------------------------------------------

    @Test
    void criticalKillCarriesLevelAndText() {
        // spec: P7.1#O1 — a test @Stake(CRITICAL, text="null-input branch") kills mutant M; M's
        // finding is CRITICAL and carries the text, not the mutation's own description alone.
        Stake resolved = StakeResolver.resolve(
                List.of(Stake.of(StakeLevel.CRITICAL, Set.of(), "null-input branch")), "someOp");
        assertEquals(StakeLevel.CRITICAL, resolved.getLevel());
        assertEquals("null-input branch", resolved.getText());
    }

    @Test
    void ignorableCoveringSurvivorIsIgnorable() {
        // spec: P7.1#O2 — a survivor covered only by an @Stake(IGNORABLE) test reports IGNORABLE,
        // not NORMAL; the covering test's level is read, not just the killing test's.
        Stake resolved = StakeResolver.resolve(
                List.of(Stake.of(StakeLevel.IGNORABLE, Set.of(), "")), "someOp");
        assertEquals(StakeLevel.IGNORABLE, resolved.getLevel());
    }

    @Test
    void maximumWinsRegardlessOfOrder() {
        // spec: P7.1#O3 — covered by CRITICAL and NORMAL tests, the finding is the maximum CRITICAL
        // regardless of the order the stakes appear, so discovery order cannot flip the level.
        assertEquals(StakeLevel.CRITICAL,
                StakeResolver.resolve(
                        List.of(
                                Stake.of(StakeLevel.CRITICAL, Set.of(), ""),
                                Stake.of(StakeLevel.NORMAL, Set.of(), "")),
                        "someOp")
                        .getLevel());
        assertEquals(StakeLevel.CRITICAL,
                StakeResolver.resolve(
                        List.of(
                                Stake.of(StakeLevel.NORMAL, Set.of(), ""),
                                Stake.of(StakeLevel.CRITICAL, Set.of(), "")),
                        "someOp")
                        .getLevel());
    }

    @Test
    void unannotatedKillAndEmptyCollectionAreNormal() {
        // spec: P7.1#O4 — a test with no @Stake kills M: the finding is NORMAL with no text; an
        // empty collection of owning stakes resolves to the same NORMAL default.
        Stake normal = StakeResolver.resolve(List.of(Stake.normal()), "someOp");
        assertEquals(StakeLevel.NORMAL, normal.getLevel());
        assertEquals("", normal.getText());
        Stake empty = StakeResolver.resolve(List.of(), "someOp");
        assertEquals(StakeLevel.NORMAL, empty.getLevel());
        assertEquals("", empty.getText());
    }

    @Test
    void mutatorScopeLimitsTheLevel() {
        // spec: P7.1#O5 — @Stake(CRITICAL, mutators={SWAP_PARAMS}) inflates only the SWAP_PARAMS
        // finding; a FIELD_WRITES mutant killed by the same scoped test stays NORMAL. The operator
        // arrives as the fully-qualified id ("bradley.SWAP_PARAMS"), so the bare name in the
        // annotation must still match.
        List<Stake> scoped = List.of(Stake.of(StakeLevel.CRITICAL, Set.of("SWAP_PARAMS"), ""));
        assertEquals(StakeLevel.CRITICAL, StakeResolver.resolve(scoped, "bradley.SWAP_PARAMS").getLevel());
        assertEquals(StakeLevel.NORMAL, StakeResolver.resolve(scoped, "bradley.FIELD_WRITES").getLevel());
        // A fully-qualified name in the annotation matches too.
        List<Stake> qualified = List.of(Stake.of(StakeLevel.CRITICAL, Set.of("bradley.SWAP_PARAMS"), ""));
        assertEquals(StakeLevel.CRITICAL, StakeResolver.resolve(qualified, "bradley.SWAP_PARAMS").getLevel());
    }

    @Test
    void readResolvesOverloadedMethodsByDescriptor() {
        // spec: P7.1#O9 — an overloaded test-method name (m() vs m(int)) is resolved by parameter
        // descriptor, not treated as an ambiguous name that aborts the whole report.
        byte[] bytes = classWithOverloadedMethods();
        assertEquals(StakeLevel.CRITICAL, StakeResolver.read(bytes, "m", "()").getLevel());
        assertEquals(StakeLevel.IGNORABLE, StakeResolver.read(bytes, "m", "(I)").getLevel());
    }

    @Test
    void ofTestResolvesOverloadedMethodFromTheIdentifier() {
        // spec: P7.1#O9 — the [method:name(params)] segment carries the parameter types, so an
        // overloaded name resolves to the correct method's stake through the identifier.
        byte[] bytes = classWithOverloadedMethods();
        String id = "com.example.O.[engine:junit-jupiter]/[class:com.example.O]/[method:m(int)]";
        Stake stake = StakeResolver.ofTest(id, name -> "com.example.O".equals(name) ? bytes : null);
        assertEquals(StakeLevel.IGNORABLE, stake.getLevel());
    }

    // --- read() --------------------------------------------------------------

    @Test
    void methodLevelOverridesClassLevel() {
        // spec: P7.1#O6 — a class @Stake(CRITICAL) whose one method is @Stake(IGNORABLE): the
        // overridden method resolves IGNORABLE, every other method falls back to the class CRITICAL.
        byte[] bytes = classWithCriticalAndIgnorableMethod();
        assertEquals(StakeLevel.IGNORABLE, StakeResolver.read(bytes, "m").getLevel());
        assertEquals(StakeLevel.CRITICAL, StakeResolver.read(bytes, "n").getLevel());
    }

    // --- mutators-array convention (ruled 2026-12-11: omitted = ALL, empty = NONE) ---

    @Test
    void explicitlyEmptyMutatorsMeansNoneAndWarns() {
        // spec: P7.1#O11 — an explicitly empty mutators array applies to no operator: the
        // annotation is discarded as absent (read() falls through to the class stake, then
        // normal), and the likely user error is warned about.
        byte[] bytes = classWithEmptyMutatorsStake();
        List<LogRecord> records = captureWarnings(() -> {
            Stake resolved = StakeResolver.read(bytes, "m");
            assertEquals(StakeLevel.NORMAL, resolved.getLevel());
        });
        assertEquals(1, records.size());
        assertTrue(records.get(0).getMessage().contains("no mutators set"));
    }

    @Test
    void omittedMutatorsMeansAllAndDoesNotWarn() {
        // spec: P7.1#O11 — the omitted form is the documented blanket: @Stake with no mutators
        // pair applies to every operator, and no warning is logged.
        byte[] bytes = classWithCriticalAndIgnorableMethod();
        List<LogRecord> records = captureWarnings(() -> {
            Stake resolved = StakeResolver.read(bytes, "m");
            assertEquals(StakeLevel.IGNORABLE, resolved.getLevel());
        });
        assertTrue(records.isEmpty());
    }

    @Test
    void explicitlyEmptyClassStakeIsInertNotBlanket() {
        // spec: P7.1#O11 — an explicitly empty class-level array is inert, not blanket: with no
        // method annotation the read falls through to normal (there is no class stake to
        // inherit), with one warning.
        byte[] bytes = classWithEmptyMutatorsClassStake();
        List<LogRecord> records = captureWarnings(() -> {
            assertEquals(StakeLevel.NORMAL, StakeResolver.read(bytes, "m").getLevel());
        });
        assertEquals(1, records.size());
    }

    @Test
    void readerReadsAnExplicitMutatorList() {
        // spec: P7.1#O5 — reader-level scoped form: @Stake(CRITICAL, mutators={"SWAP_PARAMS"})
        // reads the array values into the stake.
        Stake resolved = StakeResolver.read(classWithScopedStake(), "m");
        assertEquals(StakeLevel.CRITICAL, resolved.getLevel());
        assertEquals(Set.of("SWAP_PARAMS"), resolved.getMutators());
    }

    // --- failsBuild() --------------------------------------------------------

    @Test
    void onlyCriticalFailsTheBuild() {
        // spec: P7.1#O7 — any CRITICAL finding fails the build; IMPORTANT and below do not, and an
        // empty set of findings does not fail.
        assertTrue(StakeResolver.failsBuild(List.of(StakeLevel.CRITICAL, StakeLevel.NORMAL)));
        assertFalse(StakeResolver.failsBuild(List.of(StakeLevel.NORMAL, StakeLevel.IMPORTANT)));
        assertFalse(StakeResolver.failsBuild(List.of()));
    }

    // --- invariants ----------------------------------------------------------

    @Test
    void unannotatedTestIsNormalWithoutText() {
        // spec: P7.1#I2 — no @Stake contributes NORMAL and no text, so absence is the default, not
        // a distinct state a scanner could misread.
        byte[] bytes = unannotatedClass();
        Stake normal = StakeResolver.read(bytes, "m");
        assertEquals(StakeLevel.NORMAL, normal.getLevel());
        assertEquals("", normal.getText());
        assertEquals(Set.of(), normal.getMutators());
    }

    @Test
    void resolveIsDeterministic() {
        // spec: P7.1#I3 — the same stakes and operator resolve to the same level on every call,
        // regardless of discovery order or map/hash iteration order.
        List<Stake> stakes = List.of(
                Stake.of(StakeLevel.NORMAL, Set.of(), ""),
                Stake.of(StakeLevel.CRITICAL, Set.of(), "x"));
        Stake first = StakeResolver.resolve(stakes, "op");
        Stake second = StakeResolver.resolve(stakes, "op");
        assertEquals(first, second);
    }

    @Test
    void tiedLevelsResolveDeterministicallyAcrossOrders() {
        // spec: P7.1#I3 — two stakes at the same level with different text resolve to the same stake
        // regardless of arrival order, so discovery order cannot flip which text is reported.
        Stake alpha = Stake.of(StakeLevel.CRITICAL, Set.of(), "alpha");
        Stake beta = Stake.of(StakeLevel.CRITICAL, Set.of(), "beta");
        assertEquals(StakeResolver.resolve(List.of(alpha, beta), "op"),
                StakeResolver.resolve(List.of(beta, alpha), "op"));
    }

    @Test
    void ofTestReadsTheMethodStakeFromTheIdentifier() {
        // spec: P7.1#O9 — a killing/covering test identifier resolves to its method's @Stake
        // (method-level overriding class-level), read through the byte reader.
        byte[] bytes = classWithCriticalAndIgnorableMethod();
        String id = "com.example.T.[engine:junit-jupiter]/[class:com.example.T]/[method:m()]";
        Stake stake = StakeResolver.ofTest(id, name -> "com.example.T".equals(name) ? bytes : null);
        assertEquals(StakeLevel.IGNORABLE, stake.getLevel());
    }

    @Test
    void ofTestFallsBackToNormalWhenTheClassIsAbsent() {
        // spec: P7.1#O9 — a test whose class bytes are absent contributes NORMAL, not a failure.
        String id = "com.example.Missing.[engine:junit-jupiter]/[class:com.example.Missing]/[method:m()]";
        Stake stake = StakeResolver.ofTest(id, name -> null);
        assertEquals(StakeLevel.NORMAL, stake.getLevel());
    }

    private static byte[] unannotatedClass() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/U", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Builds {@code com/example/T} with a class-level {@code @Stake(CRITICAL)}, a method {@code m()}
     * carrying {@code @Stake(IGNORABLE)}, and a method {@code n()} with no method annotation.
     */
    private static byte[] classWithCriticalAndIgnorableMethod() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);

        AnnotationVisitor ca = cw.visitAnnotation("Lbradley/annotations/Stake;", false);
        ca.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        ca.visitEnd();

        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor ma = m.visitAnnotation("Lbradley/annotations/Stake;", false);
        ma.visitEnum("level", "Lbradley/annotations/StakeLevel;", "IGNORABLE");
        ma.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();

        MethodVisitor n = cw.visitMethod(Opcodes.ACC_PUBLIC, "n", "()V", null, null);
        n.visitCode();
        n.visitInsn(Opcodes.RETURN);
        n.visitMaxs(0, 0);
        n.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Builds {@code com/example/O} with two overloads of {@code m}: {@code m()} {@code @Stake(CRITICAL)}
     * and {@code m(int)} {@code @Stake(IGNORABLE)}. */
    private static byte[] classWithOverloadedMethods() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/O", null, "java/lang/Object", null);

        MethodVisitor noArg = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor noArgStake = noArg.visitAnnotation("Lbradley/annotations/Stake;", false);
        noArgStake.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        noArgStake.visitEnd();
        noArg.visitCode();
        noArg.visitInsn(Opcodes.RETURN);
        noArg.visitMaxs(0, 0);
        noArg.visitEnd();

        MethodVisitor intArg = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "(I)V", null, null);
        AnnotationVisitor intArgStake = intArg.visitAnnotation("Lbradley/annotations/Stake;", false);
        intArgStake.visitEnum("level", "Lbradley/annotations/StakeLevel;", "IGNORABLE");
        intArgStake.visitEnd();
        intArg.visitCode();
        intArg.visitInsn(Opcodes.RETURN);
        intArg.visitMaxs(0, 0);
        intArg.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Builds {@code com/example/E} whose method {@code m()} carries
     * {@code @Stake(CRITICAL, mutators={})} — an explicitly empty array.
     */
    private static byte[] classWithEmptyMutatorsStake() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/E", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor ma = m.visitAnnotation("Lbradley/annotations/Stake;", false);
        ma.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        ma.visitArray("mutators").visitEnd();
        ma.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Builds {@code com/example/EC} with a class-level {@code @Stake(CRITICAL, mutators={})} and a
     * plain method {@code m()} carrying no annotation.
     */
    private static byte[] classWithEmptyMutatorsClassStake() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/EC", null, "java/lang/Object", null);
        AnnotationVisitor ca = cw.visitAnnotation("Lbradley/annotations/Stake;", false);
        ca.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        ca.visitArray("mutators").visitEnd();
        ca.visitEnd();
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /**
     * Builds {@code com/example/S} whose method {@code m()} carries
     * {@code @Stake(CRITICAL, mutators={"SWAP_PARAMS"})}.
     */
    private static byte[] classWithScopedStake() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/S", null, "java/lang/Object", null);
        MethodVisitor m = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null);
        AnnotationVisitor ma = m.visitAnnotation("Lbradley/annotations/Stake;", false);
        ma.visitEnum("level", "Lbradley/annotations/StakeLevel;", "CRITICAL");
        AnnotationVisitor arr = ma.visitArray("mutators");
        arr.visit("mutators", "SWAP_PARAMS");
        arr.visitEnd();
        ma.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    /** Runs {@code body} with WARNING records on the {@code bradley.pit.stake} logger captured. */
    private static List<LogRecord> captureWarnings(Runnable body) {
        Logger log = Logger.getLogger("bradley.pit.stake");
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

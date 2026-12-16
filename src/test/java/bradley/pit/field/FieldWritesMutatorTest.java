/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassByteArraySource;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Mutant;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for {@code bradley.FIELD_WRITES}, derived from {@code docs/history/contracts/P2.11.md}
 * only. The mutator is driven through PIT's own engine over fixtures compiled into this source set, and
 * mutants are loaded in a throw-away class loader so the JVM verifier decides legality. Each test names
 * the contract row it encodes — {@code P2.11#O<n>} or {@code P2.11#I<n>} — in its {@code spec:} line.
 */
class FieldWritesMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/field/FieldWritesMutatorTest.java";

    @Test
    void removingTheWriteLeavesThePriorValueForTheDownstreamRead() throws Exception {
        // spec: P2.11#O1, P2.11#I3 — a field written then read downstream: the mutant is killed
        // because the read sees the field's prior value, not the written value; and the prior value is
        // non-default (42), so a substitution of null/0 would be caught, not just "a different value".
        final int baseline = (Integer) callInstance(O1Fixture.class, "run");
        assertEquals(99, baseline, "the unmutated fixture writes and reads back 99");

        final MutationDetails details = inMethod(mutantsOf(O1Fixture.class), "run");
        final int mutated = (Integer) callInstance(mutantClass(O1Fixture.class, details), "run");
        assertEquals(42, mutated, "removing the write must leave the exact prior value (42), not a default");
    }

    @Test
    void aWriteThatIsNeverReadIsIndistinguishableSoTheMutantSurvives() throws Exception {
        // spec: P2.11#O2 — a field written but never read: the mutant is equivalent and survives. There
        // is no discriminating test by design; this row only asserts the site still yields one mutant
        // whose removal is unobservable.
        final List<MutationDetails> found = mutantsOf(O2Fixture.class);
        assertEquals(1, found.size(), "a write that is never read is still a matched site, got: " + found);

        final int baseline = (Integer) callInstance(O2Fixture.class, "run");
        final int mutated = (Integer) callInstance(mutantClass(O2Fixture.class, found.get(0)), "run");
        assertEquals(baseline, mutated, "the mutant is behaviourally identical to the original");
    }

    @Test
    void aStaticWriteIsNotMatchedOnlyTheNonStaticWriteYieldsAMutant() throws Exception {
        // spec: P2.11#O3, P2.11#I5 — a PUTSTATIC beside a PUTFIELD: the count counts only the
        // non-static site, and the static write is silent.
        final List<MutationDetails> found = mutantsOf(O3Fixture.class);
        assertEquals(1, found.size(), "only the non-static write may be mutated, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("field = 7"),
                "the single mutant must be the non-static write, got line: " + sourceLineAt(found.get(0).getLineNumber()));
    }

    @Test
    void theSwapFormStillEvaluatesTheValueExpression() throws Exception {
        // spec: P2.11#O4 — under the swap id, bump() runs once (its result discarded) and the field is
        // unchanged: the value expression is evaluated, only the write is removed.
        final int baseline = (Integer) callInstance(SideEffectFixture.class, "run");
        assertEquals(10, baseline, "the unmutated fixture writes bump()'s result");
        assertEquals(1, FieldWriteProbe.calls, "the baseline evaluates bump() once");

        final MutationDetails details = inMethod(mutantsOf(SideEffectFixture.class), "run");
        final int mutated = (Integer) callInstance(mutantClass(SideEffectFixture.class, details), "run");
        assertEquals(1, mutated, "the field is unchanged (prior value 1), the write removed");
        assertEquals(1, FieldWriteProbe.calls, "swap still evaluates the value expression, so bump() runs once");
    }

    @Test
    void twoWritesOnDifferentLinesAreReportedAtTheirOwnLines() throws Exception {
        // spec: P2.11#O5, P2.11#I6 — two writes on different lines must be reported at the line of each
        // write, not the enclosing method's first line.
        final List<MutationDetails> found = mutantsOf(O5Fixture.class);
        assertEquals(2, found.size(), "one mutant per write site, and there are two sites, got: " + found);

        final int first = found.get(0).getLineNumber();
        final int second = found.get(1).getLineNumber();
        assertNotEquals(first, second, "two writes on different lines must not share a position");
        assertTrue(sourceLineAt(first).contains("a = 1"), "line " + first + " is not the first write: " + sourceLineAt(first));
        assertTrue(sourceLineAt(second).contains("b = 2"), "line " + second + " is not the second write: " + sourceLineAt(second));
    }

    @Test
    void aLongFieldWriteStillVerifiesAndKeepsItsPriorValue() throws Exception {
        // spec: P2.11#O6, P2.11#I1 — a two-slot value must be dropped as two slots; loading the mutant
        // asserts no VerifyError, and the field keeps its prior value.
        final long baseline = (Long) callInstance(O6LongFixture.class, "run");
        assertEquals(1234567890123L, baseline, "the unmutated fixture writes and reads back the long");

        final MutationDetails details = inMethod(mutantsOf(O6LongFixture.class), "run");
        final Class<?> loaded = mutantClass(O6LongFixture.class, details); // throws VerifyError if one slot is dropped
        final long mutated = (Long) callInstance(loaded, "run");
        assertEquals(7L, mutated, "the two-slot write removed cleanly, the prior value (7) survives");
    }

    @Test
    void aFinalFieldWrittenInItsConstructorStillYieldsAMutant() throws Exception {
        // spec: P2.11#O7, P2.11#I1 — a write to a final field inside <init> still yields one mutant,
        // but the write is kept and its value substituted with the default (0): removal would leave the
        // field unassigned and fail verification.
        final MutationDetails details = only(mutantsOf(O7FinalFixture.class));
        assertEquals("<init>", details.getMethod(), "the write is the constructor's assignment");

        final Class<?> loaded = mutantClass(O7FinalFixture.class, details); // VerifyError if removed
        final int mutated = (Integer) callInstance(loaded, "get");
        assertEquals(0, mutated, "the final field holds its default (0) — written, not left unassigned");
    }

    @Test
    void aWriteInsideASyntheticMethodYieldsNoMutant() throws Exception {
        // spec: P2.11#O9 — a write inside a synthetic/bridge method must not be mutated: the count must
        // exclude it, leaving only the user-written method's write.
        final byte[] bytes = bridgeFixture();
        final ClassByteArraySource source = candidate -> sameClass(candidate, "bradley.pit.field.BridgeFixture")
                ? Optional.of(bytes)
                : classBytes(candidate);

        final List<MutationDetails> found = mutantsOf("bradley.pit.field.BridgeFixture", source);
        assertEquals(1, found.size(), "only the user-written method may be mutated, got: " + found);
        assertEquals("run", found.get(0).getMethod(), "the mutant must belong to the non-synthetic method");
    }

    @Test
    void anArrayStoreAndAReadAreLeftUntouched() throws Exception {
        // spec: P2.11#I5 — an array store (IASTORE) and a GETFIELD are silent; only the PUTFIELD sites
        // contribute mutants.
        final List<MutationDetails> found = mutantsOf(I5Fixture.class);
        assertEquals(2, found.size(), "exactly the two PUTFIELD sites, the store and read add none, got: " + found);
    }

    @Test
    void theMutantRemovesTheWriteRatherThanSubstitutingIt() throws Exception {
        // spec: P2.11#I3, P2.11#I4 — removal, not substitution: the PUTFIELD is absent from the mutant,
        // never rewritten to a different value; and one mutant per site, never an unchanged write.
        final MutationDetails details = inMethod(mutantsOf(O1Fixture.class), "run");
        final byte[] original = classBytes(O1Fixture.class.getName()).orElseThrow();
        final byte[] mutated = mutater(FieldWritesMutatorTest::classBytes).getMutation(details.getId()).getBytes();

        assertEquals(1, putFieldCount(original, "run", "value"), "the original run() writes value once");
        assertEquals(0, putFieldCount(mutated, "run", "value"), "the mutant must not write value at all");
    }

    @Test
    void mutantsOnOneLineAreDistinguishedByAStableOrdinal() throws Exception {
        // spec: P2.11#I6 — two mutants on one line are distinguished by a stable ordinal.
        final List<MutationDetails> found = mutantsOf(OrdinalFixture.class);
        assertEquals(2, found.size(), "both writes on the line must be reported");
        assertEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(), "precondition: both writes are on one line");
        assertNotEquals(found.get(0).getId(), found.get(1).getId(), "same line, so the identifiers must differ by ordinal");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.11#I1, P2.11#I2 — each emitted mutant loads and links; a VerifyError is an operator
        // defect, never a test finding. Loading also proves the stack after the removed write is
        // balanced (I2), since an unbalanced mutant fails verification at the next instruction.
        for (final Class<?> fixture : List.of(O1Fixture.class, SideEffectFixture.class,
                O6LongFixture.class, O7FinalFixture.class, O5Fixture.class, I5Fixture.class)) {
            assertEveryMutantVerifies(fixture);
        }
    }

    // ---------------------------------------------------------------- harness

    @Test
    void aChainedAssignmentStillYieldsOneMutantPerWrite() throws Exception {
        // spec: P2.11 — amendment A1: the swap form still mutates each write of a chained assignment
        // (it pops the local copies, leaving the shared value for the sibling write intact).
        final List<MutationDetails> found = mutantsOf(ChainedFixture.class);
        assertEquals(2, found.size(), "one mutant per write, got: " + found);
    }

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new FieldWritesMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(FieldWritesMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static List<MutationDetails> mutantsOf(final String name, final ClassByteArraySource source) {
        return mutater(source).findMutations(ClassName.fromString(name));
    }

    private static void assertEveryMutantVerifies(final Class<?> fixture) throws Exception {
        final List<MutationDetails> found = mutantsOf(fixture);
        assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
        for (final MutationDetails details : found) {
            final Mutant mutant = mutater(FieldWritesMutatorTest::classBytes).getMutation(details.getId());
            final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
            assertEquals(fixture.getName(), loaded.getName());
            assertFalse(loaded.isInterface());
        }
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static MutationDetails inMethod(final List<MutationDetails> found, final String method) {
        for (final MutationDetails details : found) {
            if (method.equals(details.getMethod())) {
                return details;
            }
        }
        throw new AssertionError("no mutant in method " + method + ": " + found);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(FieldWritesMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(FieldWritesMutatorTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String requested, final boolean resolve) throws ClassNotFoundException {
                if (!name.equals(requested)) {
                    return super.loadClass(requested, resolve);
                }
                synchronized (getClassLoadingLock(requested)) {
                    final Class<?> loaded = findLoadedClass(requested);
                    return null == loaded ? defineClass(requested, bytes, 0, bytes.length) : loaded;
                }
            }
        };
        return Class.forName(name, true, loader);
    }

    private static Object callInstance(final Class<?> type, final String method) throws Exception {
        final Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        final Object instance = constructor.newInstance();
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(instance);
    }

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = FieldWritesMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean sameClass(final String left, final String right) {
        return left.replace('/', '.').equals(right.replace('/', '.'));
    }

    /** Counts PUTFIELD instructions targeting a named field in a named method. */
    private static int putFieldCount(final byte[] bytes, final String method, final String fieldName) {
        final int[] count = {0};
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name,
                    final String descriptor, final String signature, final String[] exceptions) {
                if (!name.equals(method)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitFieldInsn(final int opcode, final String owner,
                            final String fname, final String fdesc) {
                        if (Opcodes.PUTFIELD == opcode && fieldName.equals(fname)) {
                            count[0]++;
                        }
                    }
                };
            }
        }, 0);
        return count[0];
    }

    /**
     * A class with a normal {@code run()} method that writes a field, and a synthetic bridge method that
     * writes the same field. The bridge write must be excluded from the mutant count. Hand-written so the
     * synthetic flag and the write are guaranteed to coexist.
     */
    private static byte[] bridgeFixture() {
        final String owner = "bradley/pit/field/BridgeFixture";
        final ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC, "value", "I", null, null).visitEnd();

        final MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();

        final MethodVisitor run = writer.visitMethod(Opcodes.ACC_PUBLIC, "run", "()V", null, null);
        run.visitCode();
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitIntInsn(Opcodes.BIPUSH, 42);
        run.visitFieldInsn(Opcodes.PUTFIELD, owner, "value", "I");
        run.visitInsn(Opcodes.RETURN);
        run.visitMaxs(0, 0);
        run.visitEnd();

        final MethodVisitor bridge = writer.visitMethod(
                Opcodes.ACC_PUBLIC | Opcodes.ACC_BRIDGE | Opcodes.ACC_SYNTHETIC, "bridge", "(I)V", null, null);
        bridge.visitCode();
        bridge.visitVarInsn(Opcodes.ALOAD, 0);
        bridge.visitVarInsn(Opcodes.ILOAD, 1);
        bridge.visitFieldInsn(Opcodes.PUTFIELD, owner, "value", "I");
        bridge.visitInsn(Opcodes.RETURN);
        bridge.visitMaxs(0, 0);
        bridge.visitEnd();

        writer.visitEnd();
        return writer.toByteArray();
    }

    private static String sourceLineAt(final int line) throws IOException {
        final List<String> lines = Files.readAllLines(Path.of(TEST_SOURCE));
        assertTrue(0 < line && line <= lines.size(), "reported line " + line + " is outside the source");
        return lines.get(line - 1).trim();
    }
}

final class O1Fixture {

    private int value = 42;

    int run() {
        value = 99;
        return value;
    }
}

final class O2Fixture {

    int value; // package-private: a write-only field (never read) is exactly what O2 needs

    int run() {
        value = 99; // never read again — the removal is unobservable
        return 0;
    }
}

final class O3Fixture {

    private static int stat;
    private int field;

    int run() {
        stat = 5;
        field = 7;
        return stat + field;
    }
}

final class O5Fixture {

    private int a;
    private int b;

    int run() {
        a = 1;
        b = 2;
        return a + b;
    }
}

final class O6LongFixture {

    private long value = 7L;

    long run() {
        value = 1234567890123L;
        return value;
    }
}

final class O7FinalFixture {

    private final int value;

    O7FinalFixture() {
        value = 42;
    }

    int get() {
        return value;
    }
}

final class I5Fixture {

    private final int[] arr = new int[1];
    private int field;

    void run() {
        arr[0] = 99; // IASTORE — not matched
        field = field + 1; // GETFIELD (read) then PUTFIELD — only the write is matched
    }
}

final class OrdinalFixture {

    private int a;
    private int b;

    int run() {
        a = 1; b = 2;
        return a + b;
    }
}

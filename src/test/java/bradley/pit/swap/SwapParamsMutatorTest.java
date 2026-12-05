package bradley.pit.swap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.logging.Handler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;
import java.util.logging.StreamHandler;
import org.junit.jupiter.api.BeforeEach;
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
import bradley.pit.Recorder;

/**
 * Blind acceptance tests for {@code SWAP_PARAMS}, derived from {@code docs/contracts/P2.2.md} only.
 *
 * <p>The mutator is driven through PIT's own engine over fixture classes compiled into this test
 * source set: mutants are enumerated with {@link Mutater#findMutations}, then generated and loaded
 * in a throw-away class loader so that the JVM verifier, not a hand-rolled check, decides whether a
 * mutant is legal. Each test names the contract row it encodes — {@code P2.2#O<n>} for an obligation,
 * {@code P2.2#I<n>} for an invariant — in its {@code spec:} line.
 */
class SwapParamsMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/swap/SwapParamsMutatorTest.java";

    @BeforeEach
    void clearRecorder() {
        Recorder.reset();
    }

    @Test
    void anOrderObservableCallDiffersAfterTheSwap() throws Exception {
        // spec: P2.2#O1, P2.2#I4 — substring-style order dependence: the call still runs (I4), but
        // with the last two arguments exchanged, so its result differs from the unmutated run.
        final String baseline = (String) call(SwapRow1Fixture.class, "run");
        assertEquals("first-second", baseline, "the unmutated fixture must be order-dependent");
        Recorder.reset();

        final String mutated = (String) call(
                mutantClass(SwapRow1Fixture.class, only(mutantsOf(SwapRow1Fixture.class))), "run");

        assertEquals("second-first", mutated, "the last two arguments must be exchanged");
    }

    @Test
    void aCommutativeCallLeavesTheMutantIndistinguishable() throws Exception {
        // spec: P2.2#O2 — Math.max(a, b) equals Math.max(b, a), so no input can kill the mutant.
        final int baseline = (Integer) call(SwapRow2Fixture.class, "run");
        assertEquals(5, baseline);

        final List<MutationDetails> found = mutantsOf(SwapRow2Fixture.class);
        assertEquals(1, found.size(), "the site is still a matched site, got: " + found);

        final int mutated = (Integer) call(mutantClass(SwapRow2Fixture.class, only(found)), "run");

        assertEquals(baseline, mutated, "a commutative swap cannot be distinguished by behaviour");
    }

    @Test
    void theSameValueAtBothPositionsYieldsNoMutant() throws Exception {
        // spec: P2.2#O3 — f(x, x) is a no-op under the swap, so it must not authorise a mutant;
        // only the sibling call that passes two distinct values mutates.
        final List<MutationDetails> found = mutantsOf(SwapRow3Fixture.class);

        assertEquals(1, found.size(), "only the distinct-value call mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("\"other\""),
                "the surviving mutant must be the distinct-value call, not the f(x, x) call");
    }

    @Test
    void erasureEqualArgumentsBothMutate() throws Exception {
        // spec: P2.2#I2 — the erased type (List vs List) is equal for both calls, so both mutate.
        // Generic-type equality (List<String> vs List<Integer>) is deferred — see P2.2 Amendment A1.
        final List<MutationDetails> found = mutantsOf(SwapRow4Fixture.class);

        assertEquals(2, found.size(), "both same-erased-type calls mutate, got: " + found);
    }

    @Test
    void differentlyTypedArgumentsYieldNoMutant() throws Exception {
        // spec: P2.2#O5, P2.2#I5 — a String/int pair cannot be swapped frame-neutrally, and the
        // mismatch is left silently untouched (I5); only the same-typed pair mutates.
        final List<MutationDetails> found = mutantsOf(SwapRow5Fixture.class);

        assertEquals(1, found.size(), "only the same-typed pair mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("combine(\"a\", \"b\")"),
                "the mutant must be the same-typed call, not the mixed-type call");
    }

    @Test
    void aThreeArgumentCallSwapsOnlyTheLastTwo() throws Exception {
        // spec: P2.2#O6 — with three arguments the last pair is the only frame-neutral one, so the
        // mutant swaps the last two, not the first two.
        final String baseline = (String) call(SwapRow6Fixture.class, "run");
        assertEquals("abc", baseline);

        final String mutated = (String) call(
                mutantClass(SwapRow6Fixture.class, only(mutantsOf(SwapRow6Fixture.class))), "run");

        assertEquals("acb", mutated, "the last two arguments must be swapped, not the first two");
    }

    @Test
    void aStaticAndAnInstanceCallBothMutate() throws Exception {
        // spec: P2.2#O7 — the operator is owner-agnostic, so a static call and an instance call of
        // the same shape each yield one mutant.
        final List<MutationDetails> found = mutantsOf(SwapRow7Fixture.class);

        assertEquals(2, found.size(), "both the static and the instance call must mutate, got: " + found);
        assertNotEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "the two calls sit on different lines and must report so");
    }

    @Test
    void theValuesSwapButTheExpressionsRunInOrder() throws Exception {
        // spec: P2.2#O8 — the two argument expressions still run a-then-b; only the resulting values
        // are exchanged, so the probe order is unchanged while the result is reversed.
        final String baseline = (String) call(SwapRow8Fixture.class, "run");
        assertEquals("ab", baseline);
        assertEquals(List.of("a", "b"), Recorder.SEEN, "the baseline evaluates a then b");
        Recorder.reset();

        final String mutated = (String) call(
                mutantClass(SwapRow8Fixture.class, only(mutantsOf(SwapRow8Fixture.class))), "run");

        assertEquals("ba", mutated, "the values must be exchanged");
        assertEquals(List.of("a", "b"), Recorder.SEEN,
                "the expressions must still run in their original order, a then b");
    }

    @Test
    void theCallDescriptorIsPreservedByTheSwap() throws Exception {
        // spec: P2.2#I1 — the swap exchanges the two values on the stack but never changes the call's
        // descriptor, so the frame shape is unchanged.
        final MutationDetails details = only(mutantsOf(SwapRow1Fixture.class));
        final byte[] original = classBytes(SwapRow1Fixture.class.getName())
                .orElseThrow(() -> new IllegalStateException("fixture class is missing from the test classpath"));
        final byte[] mutated = mutater(SwapParamsMutatorTest::classBytes)
                .getMutation(details.getId()).getBytes();

        final String beforeCall = instructionStream(original, "run").stream()
                .filter(s -> s.contains("combine")).findFirst().orElseThrow();
        final String afterCall = instructionStream(mutated, "run").stream()
                .filter(s -> s.contains("combine")).findFirst().orElseThrow();

        assertEquals(beforeCall, afterCall, "the call's descriptor must be preserved by the swap");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.2#I3 — a mutant must load and link; verification is the JVM's, and a VerifyError is
        // an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(SwapRow1Fixture.class, SwapRow6Fixture.class,
                SwapRow7Fixture.class, SwapRow8Fixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Mutant mutant = mutater(SwapParamsMutatorTest::classBytes).getMutation(details.getId());
                final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }

    @Test
    void aMethodWhoseStackShapeCannotBeEstablishedYieldsNoMutantsAndIsNamed() throws Exception {
        // spec: P2.2#O13, P2.2#I6 — a method whose shape cannot be established at the site yields no
        // mutant from that method and one diagnostic naming the class and the method (I6); a sibling
        // method whose shape is established is still mutated.
        final String name = "bradley.pit.UnanalysableSwapFixture";
        final byte[] bytes = unanalysableFixture();
        final ClassByteArraySource source = candidate -> sameClass(candidate, name)
                ? Optional.of(bytes)
                : classBytes(candidate);

        final Map<String, Integer> sites = swapSites(bytes);
        assertEquals(Integer.valueOf(1), sites.get("broken"),
                "precondition: the unanalysable method really contains a swap-eligible call");
        assertEquals(Integer.valueOf(1), sites.get("healthy"),
                "precondition: the sibling method contains a swap-eligible call");

        final AtomicReference<List<MutationDetails>> result = new AtomicReference<>();
        final String diagnostics = diagnosticsOf(() -> mutantsOf(name, source), result);

        assertEquals(1, result.get().size(),
                "only the method whose shape was established may be mutated, got: " + result.get());
        assertEquals("healthy", result.get().get(0).getMethod(),
                "the surviving mutant belongs to the modellable method");
        assertTrue(diagnostics.contains("UnanalysableSwapFixture"),
                "the skipped method must be named by class, got: " + diagnostics);
        assertTrue(diagnostics.contains("broken"),
                "the skipped method must be named by method, got: " + diagnostics);
    }

    @Test
    void aFieldPostIncrementDoesNotPhantomTheSwapMutant() throws Exception {
        // spec: P2.2#I6 — a DUP_X1 (javac's instance-field post-increment, `counter++`) used to be
        // simulated with the duplicated value in the wrong position, so the IADD that follows it hit a
        // type mismatch and marked the method unanalysable. A swap site registered *before* the DUP_X1
        // was then left as a byte-identical phantom: findMutations reported it, getMutation returned
        // unchanged bytes. The frame model now simulates DUP_X1 correctly, so the swap is emitted.
        final String name = "bradley.pit.DupX1SwapFixture";
        final byte[] bytes = dupX1Fixture();
        final ClassByteArraySource source = candidate -> sameClass(candidate, name)
                ? Optional.of(bytes)
                : classBytes(candidate);

        final List<MutationDetails> found = mutantsOf(name, source);
        assertEquals(1, found.size(), "the swap site must survive the DUP_X1, got: " + found);

        final byte[] mutated = mutater(source).getMutation(found.get(0).getId()).getBytes();
        assertTrue(instructionStream(mutated, "run").contains(String.valueOf(Opcodes.SWAP)),
                "the mutant must emit a SWAP, not a byte-identical phantom");
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new SwapParamsMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(SwapParamsMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static List<MutationDetails> mutantsOf(final String name, final ClassByteArraySource source) {
        return mutater(source).findMutations(ClassName.fromString(name));
    }

    /** Counts the swap-eligible {@code pick} call sites per method, so a fixture cannot pass by having none. */
    private static Map<String, Integer> swapSites(final byte[] bytes) {
        final Map<String, Integer> sites = new LinkedHashMap<>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name,
                    final String descriptor, final String signature, final String[] exceptions) {
                sites.put(name, 0);
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(final int opcode, final String owner,
                            final String insnName, final String desc, final boolean itf) {
                        if (Opcodes.INVOKESTATIC == opcode && "pick".equals(insnName)) {
                            sites.put(name, sites.get(name) + 1);
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG);
        return sites;
    }

    /**
     * Serialises a method's instruction stream (opcode + operands) as strings, so two versions of a
     * method can be diffed instruction-for-instruction. Debug info, labels and frames are excluded.
     */
    private static List<String> instructionStream(final byte[] bytes, final String methodName) {
        final List<String> stream = new ArrayList<>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name,
                    final String descriptor, final String signature, final String[] exceptions) {
                if (!name.equals(methodName)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override public void visitInsn(final int opcode) { stream.add(String.valueOf(opcode)); }
                    @Override public void visitIntInsn(final int opcode, final int operand) { stream.add(opcode + " " + operand); }
                    @Override public void visitVarInsn(final int opcode, final int var) { stream.add(opcode + " v" + var); }
                    @Override public void visitTypeInsn(final int opcode, final String type) { stream.add(opcode + " " + type); }
                    @Override public void visitFieldInsn(final int opcode, final String owner, final String name, final String desc) { stream.add(opcode + " " + owner + "." + name + ":" + desc); }
                    @Override public void visitMethodInsn(final int opcode, final String owner, final String name, final String desc, final boolean itf) { stream.add(opcode + " " + owner + "." + name + ":" + desc); }
                    @Override public void visitLdcInsn(final Object cst) { stream.add("ldc " + cst); }
                    @Override public void visitJumpInsn(final int opcode, final Label label) { stream.add(String.valueOf(opcode)); }
                };
            }
        }, ClassReader.SKIP_DEBUG);
        return stream;
    }

    /**
     * A class whose {@code broken} method reaches a swap-eligible call with a String on one side of a
     * join and an int on the other, so no frame can be computed for it; {@code healthy} is the same
     * site on straight-line code. The class parses (only its frame analysis is impossible) and is
     * never executed.
     */
    private static byte[] unanalysableFixture() {
        final String owner = "bradley/pit/UnanalysableSwapFixture";
        final ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_5, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);

        final MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();

        final MethodVisitor pick = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "pick",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, null);
        pick.visitCode();
        pick.visitVarInsn(Opcodes.ALOAD, 0);
        pick.visitInsn(Opcodes.ARETURN);
        pick.visitMaxs(0, 0);
        pick.visitEnd();

        final MethodVisitor healthy = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "healthy",
                "()Ljava/lang/String;", null, null);
        healthy.visitCode();
        healthy.visitLdcInsn("a");
        healthy.visitLdcInsn("b");
        healthy.visitMethodInsn(Opcodes.INVOKESTATIC, owner, "pick",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
        healthy.visitInsn(Opcodes.ARETURN);
        healthy.visitMaxs(0, 0);
        healthy.visitEnd();

        final MethodVisitor broken = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "broken",
                "(Z)Ljava/lang/String;", null, null);
        broken.visitCode();
        final Label other = new Label();
        final Label join = new Label();
        broken.visitVarInsn(Opcodes.ILOAD, 0);
        broken.visitJumpInsn(Opcodes.IFEQ, other);
        broken.visitLdcInsn("a");
        broken.visitJumpInsn(Opcodes.GOTO, join);
        broken.visitLabel(other);
        broken.visitInsn(Opcodes.ICONST_1);
        broken.visitLabel(join);
        broken.visitLdcInsn("b");
        broken.visitMethodInsn(Opcodes.INVOKESTATIC, owner, "pick",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
        broken.visitInsn(Opcodes.ARETURN);
        broken.visitMaxs(0, 0);
        broken.visitEnd();

        writer.visitEnd();
        return writer.toByteArray();
    }

    /** A class whose {@code run} method holds a swap-eligible {@code pick} call followed by an
     * instance-field post-increment ({@code counter++}), which javac compiles to a {@code DUP_X1}. The
     * method is valid bytecode and is never executed; it exists to prove the frame model survives a
     * {@code DUP_X1} after a site has been registered. */
    private static byte[] dupX1Fixture() {
        final String owner = "bradley/pit/DupX1SwapFixture";
        final ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_5, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC, "counter", "I", null, null);

        final MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();

        final MethodVisitor pick = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "pick",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", null, null);
        pick.visitCode();
        pick.visitVarInsn(Opcodes.ALOAD, 0);
        pick.visitInsn(Opcodes.ARETURN);
        pick.visitMaxs(0, 0);
        pick.visitEnd();

        final MethodVisitor run = writer.visitMethod(Opcodes.ACC_PUBLIC, "run", "()Ljava/lang/String;", null, null);
        run.visitCode();
        run.visitLdcInsn("a");
        run.visitLdcInsn("b");
        run.visitMethodInsn(Opcodes.INVOKESTATIC, owner, "pick",
                "(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;", false);
        run.visitVarInsn(Opcodes.ASTORE, 1);
        // counter++ as a used value: the DUP_X1 keeps the object ref alive under the field read.
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitInsn(Opcodes.DUP);
        run.visitFieldInsn(Opcodes.GETFIELD, owner, "counter", "I");
        run.visitInsn(Opcodes.DUP_X1);
        run.visitInsn(Opcodes.ICONST_1);
        run.visitInsn(Opcodes.IADD);
        run.visitFieldInsn(Opcodes.PUTFIELD, owner, "counter", "I");
        run.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "toString", "(I)Ljava/lang/String;", false);
        run.visitInsn(Opcodes.POP);
        run.visitVarInsn(Opcodes.ALOAD, 1);
        run.visitInsn(Opcodes.ARETURN);
        run.visitMaxs(0, 0);
        run.visitEnd();

        writer.visitEnd();
        return writer.toByteArray();
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(SwapParamsMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(SwapParamsMutatorTest.class.getClassLoader()) {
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

    private static Object call(final Class<?> type, final String method) throws Exception {
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(null);
    }

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = SwapParamsMutatorTest.class.getResourceAsStream("/" + resource)) {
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

    /** Runs the action with stdout, stderr and java.util.logging captured into one string. */
    private static String diagnosticsOf(final java.util.function.Supplier<?> action,
            final AtomicReference<List<MutationDetails>> result) {
        final ByteArrayOutputStream captured = new ByteArrayOutputStream();
        final PrintStream mirror = new PrintStream(captured, true, StandardCharsets.UTF_8);
        final Logger root = Logger.getLogger("");
        final Handler handler = new StreamHandler(captured, new SimpleFormatter());
        root.addHandler(handler);
        final PrintStream oldOut = System.out;
        final PrintStream oldErr = System.err;
        System.setOut(mirror);
        System.setErr(mirror);
        try {
            result.set(cast(action.get()));
        } finally {
            System.setOut(oldOut);
            System.setErr(oldErr);
            root.removeHandler(handler);
            handler.flush();
            mirror.flush();
        }
        return captured.toString(StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static List<MutationDetails> cast(final Object value) {
        return (List<MutationDetails>) value;
    }

    private static String sourceLineAt(final int line) throws IOException {
        final List<String> lines = Files.readAllLines(testSource());
        assertTrue(0 < line && line <= lines.size(), "reported line " + line + " is outside the source");
        return lines.get(line - 1).trim();
    }

    private static Path testSource() {
        return Path.of(TEST_SOURCE);
    }
}

final class SwapRow1Fixture {

    private SwapRow1Fixture() {
    }

    static String run() {
        return combine("first", "second");
    }

    static String combine(final String a, final String b) {
        return a + "-" + b;
    }
}

final class SwapRow2Fixture {

    private SwapRow2Fixture() {
    }

    static int run() {
        return Math.max(3, 5);
    }
}

final class SwapRow3Fixture {

    private SwapRow3Fixture() {
    }

    static String run() {
        final String x = "v";
        final String same = combine(x, x);
        final String swapped = combine(x, "other");
        return same + swapped;
    }

    static String combine(final String a, final String b) {
        return a + b;
    }
}

final class SwapRow4Fixture {

    private SwapRow4Fixture() {
    }

    static String run() {
        final List<String> left = List.of("a");
        final List<String> right = List.of("b");
        final List<Integer> wrong = List.of(1);
        final String same = pick(left, right);
        final String diff = pick(left, wrong);
        return same + "|" + diff;
    }

    static String pick(final List<?> a, final List<?> b) {
        return a.size() + ":" + b.size();
    }
}

final class SwapRow5Fixture {

    private SwapRow5Fixture() {
    }

    static String run() {
        final String same = combine("a", "b");
        final String mixed = combineInt("a", 3);
        return same + mixed;
    }

    static String combine(final String a, final String b) {
        return a + b;
    }

    static String combineInt(final String s, final int i) {
        return s + i;
    }
}

final class SwapRow6Fixture {

    private SwapRow6Fixture() {
    }

    static String run() {
        return triple("a", "b", "c");
    }

    static String triple(final String x, final String y, final String z) {
        return x + y + z;
    }
}

final class SwapRow7Fixture {

    private SwapRow7Fixture() {
    }

    static String run() {
        final String viaStatic = staticPick("a", "b");
        final String viaInstance = new SwapRow7Fixture().instancePick("c", "d");
        return viaStatic + viaInstance;
    }

    static String staticPick(final String a, final String b) {
        return a + b;
    }

    String instancePick(final String a, final String b) {
        return a + b;
    }
}

final class SwapRow8Fixture {

    private SwapRow8Fixture() {
    }

    static String run() {
        return combine(probe("a"), probe("b"));
    }

    static String probe(final String v) {
        Recorder.SEEN.add(v);
        return v;
    }

    static String combine(final String a, final String b) {
        return a + b;
    }
}

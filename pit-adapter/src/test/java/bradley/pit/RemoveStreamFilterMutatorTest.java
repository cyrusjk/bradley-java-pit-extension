package bradley.pit;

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
import java.util.Arrays;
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
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for P1.5, derived from {@code docs/contracts/P1.5.md} only.
 *
 * <p>The mutator is driven through PIT's own engine over fixture classes compiled into this test
 * source set: mutants are enumerated with {@link Mutater#findMutations}, then generated and loaded
 * in a throw-away class loader so that the JVM verifier, not a hand-rolled check, decides whether a
 * mutant is legal. Each test names the contract row it encodes in its {@code oracle:} line.
 */
class RemoveStreamFilterMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/RemoveStreamFilterMutatorTest.java";

    @BeforeEach
    void clearRecorder() {
        Recorder.reset();
    }

    @Test
    void removingTheStageDropsTheRejectedElementAndNeverRunsThePredicate() throws Exception {
        // oracle: Obligations row 1 — a stream of three where the predicate rejects one: the count
        // differs by one, and the predicate records none of the elements it would have seen.
        final long baseline = Row1Fixture.count();
        assertEquals(2L, baseline, "the unmutated fixture must reject exactly one element");
        assertEquals(List.of("a", "b", "c"), Recorder.SEEN, "the baseline predicate sees every element");
        Recorder.reset();

        final long mutated = (Long) call(mutantClass(Row1Fixture.class, only(mutantsOf(Row1Fixture.class))), "count");

        assertEquals(3L, mutated, "deleting the stage must leave every element in the stream");
        assertTrue(Recorder.SEEN.isEmpty(), "a removal never evaluates the predicate, so it records nothing");
    }

    @Test
    void aPredicateThatRejectsNothingLeavesTheMutantIndistinguishable() throws Exception {
        // oracle: Obligations row 2 (equivalent) + Invariants 6 (removal, not substitution) — no
        // element is removed, so the mutant survives; and it survives because the predicate is
        // deleted, not because it was replaced by one that always accepts.
        final long baseline = Row2Fixture.count();
        assertEquals(3L, baseline);
        Recorder.reset();

        final long mutated = (Long) call(mutantClass(Row2Fixture.class, only(mutantsOf(Row2Fixture.class))), "count");

        assertEquals(baseline, mutated, "an accept-all filter cannot be distinguished by behaviour");
        assertTrue(Recorder.SEEN.isEmpty(), "the predicate was deleted, so it must not have been evaluated");
    }

    @Test
    void anEmptyStreamLeavesTheMutantIndistinguishable() throws Exception {
        // oracle: Obligations row 3 (equivalent) — nothing to filter, so the stage is unobservable;
        // the mutant is still emitted (one per matched site) and cannot be killed.
        final List<MutationDetails> found = mutantsOf(Row3Fixture.class);
        assertEquals(1, found.size(), "the site is still a matched site on an empty stream");

        final long mutated = (Long) call(mutantClass(Row3Fixture.class, only(found)), "count");

        assertEquals(0L, mutated);
        assertTrue(Recorder.SEEN.isEmpty());
    }

    @Test
    void twoFiltersInOneMethodAreReportedAtTheirOwnLines() throws Exception {
        // oracle: Obligations row 4 — two filter calls on different lines must be reported at the
        // line of each call, not at the enclosing method's first line.
        final List<MutationDetails> found = mutantsOf(Row4Fixture.class);
        assertEquals(2, found.size(), "one mutant per matched site, and there are two sites");

        final int first = found.get(0).getLineNumber();
        final int second = found.get(1).getLineNumber();
        assertNotEquals(first, second, "two mutants on different call sites must not share a position");
        assertTrue(sourceLineAt(first).contains(".filter("), "line " + first + " is not a filter call: " + sourceLineAt(first));
        assertTrue(sourceLineAt(second).contains(".filter("), "line " + second + " is not a filter call: " + sourceLineAt(second));
    }

    @Test
    void optionalIntStreamAndSameNameDifferentOwnerProduceNoMutants() throws Exception {
        // oracle: Obligations row 5 and Invariants 4 — Optional.filter, IntStream.filter and a
        // same-name, same-descriptor call on another owner are all left untouched, silently; the
        // only mutant in the fixture is the one Stream.filter site.
        final List<MutationDetails> found = mutantsOf(Row5Fixture.class);

        assertEquals(1, found.size(), "mutant count must be one, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".filter("),
                "the single mutant must be the Stream.filter site");
    }

    @Test
    void aMethodReferenceAndAnInlineLambdaEachYieldOneMutant() throws Exception {
        // oracle: Obligations row 6 — filter(this::keep) and filter(x -> keep(x)) are the same
        // shape: each yields exactly one mutant.
        final List<MutationDetails> found = mutantsOf(Row6Fixture.class);

        assertEquals(2, found.size(), "each call form yields exactly one mutant, got: " + found);
        assertNotEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "the two forms sit on different lines and must report so");
    }

    @Test
    void aBridgeMethodYieldsNoMutant() throws Exception {
        // oracle: Obligations row 7 — a generic subclass's compiler-generated bridge is synthetic
        // code the user cannot edit, so the mutant count must exclude it.
        assertTrue(Arrays.stream(Row7Fixture.class.getDeclaredMethods()).anyMatch(Method::isBridge),
                "precondition: the fixture must actually contain a bridge method");

        final List<MutationDetails> found = mutantsOf(Row7Fixture.class);

        assertEquals(1, found.size(), "only the user-written method may be mutated, got: " + found);
        assertFalse(found.get(0).getId().getLocation().getMethodDesc().endsWith(")Ljava/lang/Object;"),
                "the mutant is attributed to the bridge method");
    }

    @Test
    void aReceiverMergedFromEitherBranchYieldsOneMutant() throws Exception {
        // oracle: Obligations row 8 and Invariants 5 — the stack shape after a join, and after a join
        // inside an exception handler, must be established by analysis rather than assumed empty.
        assertEquals(1, mutantsOf(Row8Fixture.class).size(),
                "a receiver assigned in both branches of an if must still yield one mutant");
        assertEquals(1, mutantsOf(Row8HandlerFixture.class).size(),
                "a receiver merged inside a try block must still yield one mutant");
    }

    @Test
    void aMethodWhoseStackShapeCannotBeEstablishedYieldsNoMutantsAndIsNamed() throws Exception {
        // oracle: Obligations row 9 as amended by Amendment 1, and Failure behaviour — a method whose
        // stack shape cannot be established at the site yields no mutant from that method, throws
        // nothing, and emits one diagnostic naming the class and the method. A sibling method in the
        // same class, whose shape is established, is still mutated. (Class bytes PIT cannot parse are
        // not in scope: Amendment 1 defers them to the Phase 4 interceptor.)
        final String name = "bradley.pit.UnmodellableFixture";
        final byte[] bytes = unmodellableFixture();
        final ClassByteArraySource source = candidate -> sameClass(candidate, name)
                ? Optional.of(bytes)
                : classBytes(candidate);

        final Map<String, Integer> sites = filterSites(bytes);
        assertEquals(Integer.valueOf(1), sites.get("broken"),
                "precondition: the unmodellable method really contains a filter call");
        assertEquals(Integer.valueOf(1), sites.get("healthy"),
                "precondition: the sibling method contains a filter call");

        final AtomicReference<List<MutationDetails>> result = new AtomicReference<>();
        final String diagnostics = diagnosticsOf(() -> mutantsOf(name, source), result);

        assertEquals(1, result.get().size(),
                "only the method whose shape was established may be mutated, got: " + result.get());
        assertEquals("healthy", result.get().get(0).getMethod(),
                "the surviving mutant belongs to the modellable method");
        assertTrue(diagnostics.contains("UnmodellableFixture"),
                "the skipped method must be named by class, got: " + diagnostics);
        assertTrue(diagnostics.contains("broken"),
                "the skipped method must be named by method, got: " + diagnostics);
    }

    @Test
    void theMutantLeavesAValueOfTheSameTypeOnTheStack() throws Exception {
        // oracle: Invariants 1 — wherever the call left a value, the mutant leaves a value of the
        // same type, so the typed continuation after the site still runs.
        final List<String> baseline = SameShapeFixture.upper();
        assertEquals(List.of("A", "BB"), baseline);

        final List<?> mutated = (List<?>) call(mutantClass(SameShapeFixture.class, only(mutantsOf(SameShapeFixture.class))), "upper");

        assertEquals(List.of("A", "BB"), mutated, "the stream left in place must flow into the typed continuation");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // oracle: Invariants 2 — a mutant must load and link; verification is the JVM's, and a
        // VerifyError is an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(Row1Fixture.class, SameShapeFixture.class, Row8Fixture.class)) {
            final MutationDetails details = only(mutantsOf(fixture));
            final Mutant mutant = mutater(RemoveStreamFilterMutatorTest::classBytes).getMutation(details.getId());
            final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
            assertEquals(fixture.getName(), loaded.getName());
            assertFalse(loaded.isInterface());
        }
    }

    @Test
    void mutantsOnOneLineAreDistinguishedByAStableOrdinal() throws Exception {
        // oracle: Invariants 3 — two mutants on one line are distinguished by a stable ordinal, so
        // baselines keyed on position do not flap.
        final List<MutationDetails> found = mutantsOf(OrdinalFixture.class);

        assertEquals(2, found.size(), "both sites on the line must be reported");
        assertEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "precondition: both calls are on one line");
        assertNotEquals(found.get(0).getId(), found.get(1).getId(),
                "same line, so the identifiers must differ by ordinal");
    }

    @Test
    void theMutantDiffersFromTheOriginalByExactlyOneInstruction() throws Exception {
        // oracle: PLAN.md §2.2 and the Phase 1 DoD — the artefact is the mutant, so the assertion is
        // about the bytecode: one intended difference at the intended offset, not "a mutant was
        // produced". The call-swap replaces the filter invocation with the pass-through, nothing else.
        final MutationDetails details = only(mutantsOf(Row1Fixture.class));
        final byte[] original = classBytes(Row1Fixture.class.getName())
                .orElseThrow(() -> new IllegalStateException("fixture class is missing from the test classpath"));
        final byte[] mutated = mutater(RemoveStreamFilterMutatorTest::classBytes)
                .getMutation(details.getId()).getBytes();

        final List<String> before = instructionStream(original, "count");
        final List<String> after = instructionStream(mutated, "count");
        assertEquals(before.size(), after.size(), "a call-swap must neither add nor remove instructions");

        final List<String> diffs = new ArrayList<>();
        for (int i = 0; i < before.size(); i++) {
            if (!before.get(i).equals(after.get(i))) {
                diffs.add(before.get(i) + "  ->  " + after.get(i));
            }
        }
        assertEquals(1, diffs.size(), "exactly one instruction must differ, got: " + diffs);
        assertTrue(diffs.get(0).contains("java/util/stream/Stream.filter"),
                "the differing instruction must be the filter call, got: " + diffs.get(0));
        assertTrue(diffs.get(0).contains("bradley/pit/PassThrough.filter"),
                "the filter call must become the pass-through, got: " + diffs.get(0));
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new RemoveStreamFilterMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(RemoveStreamFilterMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static List<MutationDetails> mutantsOf(final String name, final ClassByteArraySource source) {
        return mutater(source).findMutations(ClassName.fromString(name));
    }

    /** Counts the Stream.filter call sites per method, so a fixture cannot pass by having none. */
    private static Map<String, Integer> filterSites(final byte[] bytes) {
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
                        if (Opcodes.INVOKEINTERFACE == opcode
                                && "filter".equals(insnName)
                                && "java/util/stream/Stream".equals(owner)) {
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
     * method can be diffed instruction-for-instruction. Debug info, labels and frames are excluded:
     * they do not change the code, and PIT recomputes frames with COMPUTE_FRAMES regardless.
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
                    @Override public void visitInvokeDynamicInsn(final String name, final String desc, final Handle bsm, final Object... args) { stream.add("invokedynamic " + name + ":" + desc); }
                    @Override public void visitLdcInsn(final Object cst) { stream.add("ldc " + cst); }
                    @Override public void visitJumpInsn(final int opcode, final Label label) { stream.add(String.valueOf(opcode)); }
                };
            }
        }, ClassReader.SKIP_DEBUG);
        return stream;
    }

    /**
     * A class whose {@code broken} method reaches a filter call with an int on one side of a join and
     * a reference on the other, so no frame can be computed for it; {@code healthy} is the same site
     * on straight-line code. The class parses (only its frame analysis is impossible) and is never
     * executed.
     */
    private static byte[] unmodellableFixture() {
        final String owner = "bradley/pit/UnmodellableFixture";
        final ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(Opcodes.V1_5, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, owner, null, "java/lang/Object", null);
        writer.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "PREDICATE",
                "Ljava/util/function/Predicate;", null, null).visitEnd();

        final MethodVisitor constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();

        final MethodVisitor healthy = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "healthy", "()J", null, null);
        healthy.visitCode();
        healthy.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/stream/Stream", "empty", "()Ljava/util/stream/Stream;", false);
        healthy.visitFieldInsn(Opcodes.GETSTATIC, owner, "PREDICATE", "Ljava/util/function/Predicate;");
        healthy.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/stream/Stream", "filter",
                "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;", true);
        healthy.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/stream/Stream", "count", "()J", true);
        healthy.visitInsn(Opcodes.LRETURN);
        healthy.visitMaxs(0, 0);
        healthy.visitEnd();

        final MethodVisitor broken = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "broken", "(Z)J", null, null);
        broken.visitCode();
        final Label other = new Label();
        final Label join = new Label();
        broken.visitVarInsn(Opcodes.ILOAD, 0);
        broken.visitJumpInsn(Opcodes.IFEQ, other);
        broken.visitInsn(Opcodes.ICONST_1);
        broken.visitJumpInsn(Opcodes.GOTO, join);
        broken.visitLabel(other);
        broken.visitInsn(Opcodes.ACONST_NULL);
        broken.visitLabel(join);
        broken.visitFieldInsn(Opcodes.GETSTATIC, owner, "PREDICATE", "Ljava/util/function/Predicate;");
        broken.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/stream/Stream", "filter",
                "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;", true);
        broken.visitMethodInsn(Opcodes.INVOKEINTERFACE, "java/util/stream/Stream", "count", "()J", true);
        broken.visitInsn(Opcodes.LRETURN);
        broken.visitMaxs(0, 0);
        broken.visitEnd();

        writer.visitEnd();
        return writer.toByteArray();
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(RemoveStreamFilterMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(RemoveStreamFilterMutatorTest.class.getClassLoader()) {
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
        try (InputStream in = RemoveStreamFilterMutatorTest.class.getResourceAsStream("/" + resource)) {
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
        final Path fromModule = Path.of(TEST_SOURCE);
        if (Files.exists(fromModule)) {
            return fromModule;
        }
        return Path.of("pit-adapter", TEST_SOURCE);
    }
}

/**
 * Records the elements a predicate was asked about, so a removal (records none) is distinguishable
 * from a substitution (records every element).
 */


final class Row1Fixture {

    private Row1Fixture() {
    }

    static long count() {
        return Stream.of("a", "b", "c").filter(Recorder.rejecting("b")).count();
    }
}

final class Row2Fixture {

    private Row2Fixture() {
    }

    static long count() {
        return Stream.of("a", "b", "c").filter(Recorder.acceptAll()).count();
    }
}

final class Row3Fixture {

    private Row3Fixture() {
    }

    static long count() {
        return Stream.<String>empty().filter(Recorder.acceptAll()).count();
    }
}

final class Row4Fixture {

    private Row4Fixture() {
    }

    static List<Long> count() {
        final long first = Stream.of("a", "b").filter(value -> 0 < value.length()).count();
        final long second = Stream.of("c", "d", "e").filter(value -> 0 < value.length()).count();
        return List.of(first, second);
    }
}

final class Row5Fixture {

    private Row5Fixture() {
    }

    static long count() {
        final Optional<String> optional = Optional.of("x").filter(value -> true);
        final long fromIntStream = IntStream.range(0, 3).filter(value -> 1 < value).count();
        final long fromStream = Stream.of("a", "b").filter(value -> true).count();
        final long otherOwner = LocalFilter.filter(Stream.of("c"), value -> true).count();
        return (optional.isPresent() ? 1 : 0) + fromIntStream + fromStream + otherOwner;
    }
}

/** Same name, same descriptor, different owner: matching on name and arity alone would catch it. */
final class LocalFilter {

    private LocalFilter() {
    }

    static Stream<String> filter(final Stream<String> stream, final Predicate<String> predicate) {
        return predicate.test("ignored") ? stream : Stream.empty();
    }
}

final class Row6Fixture {

    private Row6Fixture() {
    }

    static List<Long> count() {
        final long byReference = Stream.of("a", "bb").filter(Row6Fixture::keep).count();
        final long byLambda = Stream.of("a", "bb").filter(value -> keep(value)).count();
        return List.of(byReference, byLambda);
    }

    static boolean keep(final String value) {
        return 1 < value.length();
    }
}

interface Row7Box<T> {

    T best(List<T> values);
}

/** Generic subclass: javac emits a bridge method that delegates to {@link #best(List)}. */
final class Row7Fixture implements Row7Box<String> {

    @Override
    public String best(final List<String> values) {
        return values.stream().filter(value -> 0 < value.length()).findFirst().orElse("");
    }
}

final class Row8Fixture {

    private Row8Fixture() {
    }

    static long count(final boolean useFirst) {
        final Stream<String> chosen = useFirst ? Stream.of("a", "b") : Stream.of("c");
        return chosen.filter(value -> true).count();
    }
}

final class Row8HandlerFixture {

    private Row8HandlerFixture() {
    }

    static long count(final boolean flag) {
        try {
            final Stream<String> chosen = flag ? Stream.of("a") : Stream.of("b", "c");
            return chosen.filter(value -> true).count();
        } catch (RuntimeException e) {
            return -1L;
        }
    }
}

final class SameShapeFixture {

    private SameShapeFixture() {
    }

    static List<String> upper() {
        final Stream<String> filtered = Stream.of("a", "bb").filter(value -> true);
        return filtered.map(value -> value.toUpperCase()).collect(Collectors.toList());
    }
}

final class OrdinalFixture {

    private OrdinalFixture() {
    }

    static long count() {
        return Stream.of("a", "b").filter(value -> true).filter(value -> true).count();
    }
}

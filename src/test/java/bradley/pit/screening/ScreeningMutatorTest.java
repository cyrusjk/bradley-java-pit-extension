/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit.screening;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;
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
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Maybe;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Blind acceptance tests for the screening-mutation family, derived from
 * {@code docs/history/contracts/P2.4.md} only.
 *
 * <p>Each of the five ids replaces a whole method body with the single type-correct lattice value
 * for its return type, so the unit of mutation is the method, not the instruction. Every fixture is
 * a package-private class below; mutants are enumerated with {@link Mutater#findMutations} and
 * generated/loaded in a throw-away class loader so the JVM verifier, not a hand-rolled check,
 * decides legality.
 */
class ScreeningMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/screening/ScreeningMutatorTest.java";

    private static final MethodMutatorFactory VOID = new ScreeningVoidMutator();
    private static final MethodMutatorFactory BOOLEAN = new ScreeningBooleanMutator();
    private static final MethodMutatorFactory ZERO = new ScreeningZeroMutator();
    private static final MethodMutatorFactory EMPTY = new ScreeningEmptyMutator();
    private static final MethodMutatorFactory NULL = new ScreeningNullMutator();

    @Test
    void valueReturningMethodLosesBothEffectAndResult() throws Exception {
        // spec: P2.4#O1, P2.4#I2 — the mutant returns the lattice value (0), and it must do so by
        // removing the whole body rather than running it and discarding the result: the stored field
        // (the observable side effect) must be left untouched.
        final Object baseline = instantiate(X1Fixture.class);
        assertEquals(42, invokeInstance(baseline, "compute"), "the unmutated fixture must return 42");
        assertEquals(1, field(baseline, "counter"), "the unmutated fixture must record the side effect");

        final Object mutated = instantiate(mutantClassFor(ZERO, X1Fixture.class, "compute"));
        assertEquals(0, invokeInstance(mutated, "compute"), "the int method must return its zero, not 42");
        assertEquals(0, field(mutated, "counter"), "the body must not run, so the side effect is absent");
    }

    @Test
    void voidMethodWithSideEffectDoesNothing() throws Exception {
        // spec: P2.4#O2, P2.4#I2 — a void method's mutant is an empty body, not an early return: the
        // counter incremented in the original must stay at zero after the mutant runs.
        final Field baseCounter = X2Fixture.class.getDeclaredField("counter");
        baseCounter.setAccessible(true);
        baseCounter.set(null, 0);
        call(X2Fixture.class, "bump");
        assertEquals(1, baseCounter.get(null), "the unmutated void method must increment the counter");

        final Class<?> mutated = mutantClassFor(VOID, X2Fixture.class, "bump");
        call(mutated, "bump");
        assertEquals(0, staticField(mutated, "counter"), "the void body must be removed, leaving the counter at zero");
    }

    @Test
    void booleanTrueBecomesFalse() throws Exception {
        // spec: P2.4#O3 — the original returns true; the single boolean mutant must be false, not a
        // true-constant and not the original value.
        assertEquals(true, call(X3Fixture.class, "run"));
        assertEquals(false, call(mutantClassFor(BOOLEAN, X3Fixture.class, "run"), "run"));
    }

    @Test
    void numericWidthsEachReturnTheirOwnZero() throws Exception {
        // spec: P2.4#O4, P2.4#I3 — each primitive width returns its own zero (0, 0L, 0.0f, 0.0d);
        // collapsing them to a single int constant would emit the wrong-width value.
        assertEquals(7, (Integer) call(X4Fixture.class, "intValue"));
        assertEquals(7L, (Long) call(X4Fixture.class, "longValue"));
        assertEquals(7.5f, (Float) call(X4Fixture.class, "floatValue"));
        assertEquals(7.5d, (Double) call(X4Fixture.class, "doubleValue"));

        assertEquals(0, (Integer) call(mutantClassFor(ZERO, X4Fixture.class, "intValue"), "intValue"));
        assertEquals(0L, (Long) call(mutantClassFor(ZERO, X4Fixture.class, "longValue"), "longValue"));
        assertEquals(0.0f, (Float) call(mutantClassFor(ZERO, X4Fixture.class, "floatValue"), "floatValue"));
        assertEquals(0.0d, (Double) call(mutantClassFor(ZERO, X4Fixture.class, "doubleValue"), "doubleValue"));
    }

    @Test
    void stringMethodReturnsEmptyNotNull() throws Exception {
        // spec: P2.4#O5 — String is in the empty convention, so the mutant returns "" (length 0),
        // not null; a null would throw where empty succeeds.
        assertEquals("hello", call(X5Fixture.class, "value"));
        final Object mutated = call(mutantClassFor(EMPTY, X5Fixture.class, "value"), "value");
        assertNotNull(mutated, "a String mutant must be \"\", not null");
        assertEquals("", mutated);
    }

    @Test
    void collectionMapAndStreamReturnEmptyNotNull() throws Exception {
        // spec: P2.4#O6 — List, Map and Stream return empty values, not null; a size()/count() call
        // on the result distinguishes empty (0) from null (throws).
        assertEquals(2, ((Collection<?>) call(X6Fixture.class, "names")).size());
        assertEquals(1, ((Map<?, ?>) call(X6Fixture.class, "counts")).size());
        assertEquals(2, ((Stream<?>) call(X6Fixture.class, "stream")).count());

        final Object listMutant = call(mutantClassFor(EMPTY, X6Fixture.class, "names"), "names");
        assertNotNull(listMutant, "a List mutant must be an empty list, not null");
        assertEquals(0, ((Collection<?>) listMutant).size());

        final Object mapMutant = call(mutantClassFor(EMPTY, X6Fixture.class, "counts"), "counts");
        assertNotNull(mapMutant, "a Map mutant must be an empty map, not null");
        assertEquals(0, ((Map<?, ?>) mapMutant).size());

        final Object streamMutant = call(mutantClassFor(EMPTY, X6Fixture.class, "stream"), "stream");
        assertNotNull(streamMutant, "a Stream mutant must be Stream.empty(), not null");
        assertEquals(0, ((Stream<?>) streamMutant).count());
    }

    @Test
    void optionalReturnsEmptyNotNull() throws Exception {
        // spec: P2.4#O7 — Optional returns Optional.empty(), not null; isPresent() is safe on empty
        // and would throw on null.
        assertTrue(((Optional<?>) call(X7Fixture.class, "present")).isPresent());
        final Object mutated = call(mutantClassFor(EMPTY, X7Fixture.class, "present"), "present");
        assertNotNull(mutated, "an Optional mutant must be Optional.empty(), not null");
        assertTrue(((Optional<?>) mutated).isEmpty());
    }

    @Test
    void userDefinedReferenceReturnsNull() throws Exception {
        // spec: P2.4#O8 — a type outside the empty convention is a general reference, so the mutant
        // returns null rather than a constructed instance.
        assertNotNull(call(X8Fixture.class, "make"), "the unmutated method must return an XWidget");
        assertNull(call(mutantClassFor(NULL, X8Fixture.class, "make"), "make"),
                "a reference type outside the empty convention must return null");
    }

    @Test
    void constructorAndStaticInitializerYieldNoMutant() throws Exception {
        // spec: P2.4#O9 — <init> and <clinit> are void-like but must not be replaced (no return
        // value, uninitialised object), so only the ordinary void method mutates.
        final List<MutationDetails> found = mutantsOf(VOID, X9Fixture.class);
        assertEquals(1, found.size(), "only the void method mutates; <init>/<clinit> are excluded, got: " + found);
        assertEquals("doWork", found.get(0).getMethod());
    }

    @Test
    void abstractAndNativeMethodsYieldNoMutant() throws Exception {
        // spec: P2.4#O10 — abstract and native methods have no body to replace, so the count
        // excludes them; only the concrete method mutates.
        final List<MutationDetails> found = mutantsOf(ZERO, X10Fixture.class);
        assertEquals(1, found.size(), "only the concrete method mutates; abstract/native are excluded, got: " + found);
        assertEquals("run", found.get(0).getMethod());
    }

    @Test
    void alreadyScreeningValueIsEquivalentAndSurvives() throws Exception {
        // spec: P2.4#O11 — a method already returning its lattice value yields an equivalent mutant
        // that survives; it is still emitted (one per matched method) but indistinguishable.
        assertEquals(0, (Integer) call(X11Fixture.class, "run"));
        final List<MutationDetails> found = mutantsOf(ZERO, X11Fixture.class);
        assertEquals(1, found.size(), "the already-zero method is still a matched method");
        assertEquals(0, (Integer) call(mutantClassFor(ZERO, X11Fixture.class, "run"), "run"),
                "the mutant is equivalent: returning 0 when the original already returns 0");
    }

    @Test
    void staticAndInstanceMethodsBothMutate() throws Exception {
        // spec: P2.4#O12 — the lattice does not depend on receiver access, so a static utility method
        // and an instance method of the same type both produce a mutant.
        final List<MutationDetails> found = mutantsOf(ZERO, X12Fixture.class);
        assertEquals(2, found.size(), "both the static and the instance method must mutate, got: " + found);

        assertEquals(0, (Integer) call(mutantClassFor(ZERO, X12Fixture.class, "staticValue"), "staticValue"));
        assertEquals(0, invokeInstance(
                instantiate(mutantClassFor(ZERO, X12Fixture.class, "instanceValue")), "instanceValue"));
    }

    @Test
    void bridgeMethodYieldsNoMutant() throws Exception {
        // spec: P2.4#O13 — a generic subclass's compiler-generated bridge is synthetic code the user
        // cannot edit, so the mutant count must exclude it and only the real method mutates.
        assertTrue(Arrays.stream(X13Fixture.class.getDeclaredMethods()).anyMatch(Method::isBridge),
                "precondition: the fixture must actually contain a bridge method");

        final List<MutationDetails> found = mutantsOf(NULL, X13Fixture.class);
        assertEquals(1, found.size(), "only the real method mutates; the bridge is excluded, got: " + found);
        assertEquals("self", found.get(0).getMethod());
    }

    @Test
    void reactiveTypesReturnEmptyNotNull() throws Exception {
        // spec: P2.4#O14 — Mono/Flux/Maybe/Flowable return their empty() form, not null, so a test
        // that merely subscribes survives and only a test asserting the emitted value kills it. The
        // mutant must be a non-null empty publisher whose blocking terminal value is null.
        assertEquals("x", ((Mono<?>) call(X14Fixture.class, "mono")).block(), "baseline mono emits x");
        assertEquals("x", ((Flux<?>) call(X14Fixture.class, "flux")).blockLast(), "baseline flux emits x");
        assertEquals("x", ((Maybe<?>) call(X14Fixture.class, "maybe")).blockingGet(), "baseline maybe emits x");
        assertEquals("x", ((Flowable<?>) call(X14Fixture.class, "flowable")).blockingLast(), "baseline flowable emits x");

        final Object mono = call(mutantClassFor(EMPTY, X14Fixture.class, "mono"), "mono");
        assertNotNull(mono, "a Mono mutant must be Mono.empty(), not null");
        assertNull(((Mono<?>) mono).block(), "the empty Mono emits nothing");

        final Object flux = call(mutantClassFor(EMPTY, X14Fixture.class, "flux"), "flux");
        assertNotNull(flux, "a Flux mutant must be Flux.empty(), not null");
        assertNull(((Flux<?>) flux).blockLast(), "the empty Flux emits nothing");

        final Object maybe = call(mutantClassFor(EMPTY, X14Fixture.class, "maybe"), "maybe");
        assertNotNull(maybe, "a Maybe mutant must be Maybe.empty(), not null");
        assertTrue(((Maybe<?>) maybe).isEmpty().blockingGet(), "the empty Maybe emits nothing");

        final Object flowable = call(mutantClassFor(EMPTY, X14Fixture.class, "flowable"), "flowable");
        assertNotNull(flowable, "a Flowable mutant must be Flowable.empty(), not null");
        assertTrue(((Flowable<?>) flowable).isEmpty().blockingGet(), "the empty Flowable emits nothing");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.4#I1 — a mutant must load and link; verification is the JVM's, and a VerifyError is
        // an operator defect, never a test finding. All five ids are exercised across the fixtures.
        for (final Class<?> fixture : List.of(X1Fixture.class, X3Fixture.class, X4Fixture.class,
                X5Fixture.class, X6Fixture.class, X7Fixture.class, X8Fixture.class, X14Fixture.class,
                I3Fixture.class)) {
            for (final MethodMutatorFactory factory : List.of(VOID, BOOLEAN, ZERO, EMPTY, NULL)) {
                final List<MutationDetails> found = mutantsOf(factory, fixture);
                for (final MutationDetails details : found) {
                    final Mutant mutant = mutater(factory, ScreeningMutatorTest::classBytes)
                            .getMutation(details.getId());
                    final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                    assertEquals(fixture.getName(), loaded.getName());
                    assertFalse(loaded.isInterface());
                }
            }
        }
    }

    @Test
    void boxedNumericReturnsBoxedZero() throws Exception {
        // spec: P2.4#I3 — boxed numerics are reference types, so the mutant returns the boxed zero
        // (Integer.valueOf(0) etc.), not a primitive 0 and not null; emitting a bare 0 for a
        // reference type would be type-incorrect.
        assertEquals(42, (Integer) call(I3Fixture.class, "boxedInt"));
        assertEquals(42L, (Long) call(I3Fixture.class, "boxedLong"));
        assertEquals(42.5, (Double) call(I3Fixture.class, "boxedDouble"));

        final Object intMutant = call(mutantClassFor(ZERO, I3Fixture.class, "boxedInt"), "boxedInt");
        assertNotNull(intMutant, "boxed Integer must return Integer.valueOf(0), not null");
        assertTrue(intMutant instanceof Integer, "boxed types stay boxed, not primitive");
        assertEquals(0, ((Integer) intMutant).intValue());

        assertEquals(0L, ((Long) call(mutantClassFor(ZERO, I3Fixture.class, "boxedLong"), "boxedLong")).longValue());
        assertEquals(0.0, ((Double) call(mutantClassFor(ZERO, I3Fixture.class, "boxedDouble"), "boxedDouble")).doubleValue());
    }

    @Test
    void oneMutantPerMethodRegardlessOfBodySize() throws Exception {
        // spec: P2.4#I4 — a method yields exactly one mutant (the lattice value), never one per
        // instruction; a multi-instruction body is still a single mutant.
        final List<MutationDetails> found = mutantsOf(ZERO, I4Fixture.class);
        assertEquals(1, found.size(), "a multi-instruction body is still a single mutant, got: " + found);
    }

    @Test
    void mutantsReportedAtTheirOwnMethod() throws Exception {
        // spec: P2.4#I5 — each mutant is reported at the method it replaces, so two methods on
        // distinct lines report distinct positions, and two methods collapsed to one line are still
        // distinguished by a stable ordinal (distinct ids).
        final List<MutationDetails> distinct = mutantsOf(ZERO, I5Fixture.class);
        assertEquals(2, distinct.size(), "two methods must produce two mutants");
        assertNotEquals(distinct.get(0).getLineNumber(), distinct.get(1).getLineNumber(),
                "distinct methods must be reported at distinct lines");
        assertNotEquals(distinct.get(0).getId(), distinct.get(1).getId(),
                "distinct mutants must carry distinct ids");

        final List<MutationDetails> collapsed = mutantsOf(ZERO, I5CollapsedFixture.class);
        assertEquals(2, collapsed.size(), "two methods on one line must still produce two mutants");
        assertEquals(collapsed.get(0).getLineNumber(), collapsed.get(1).getLineNumber(),
                "precondition: both methods are on one line");
        assertNotEquals(collapsed.get(0).getId(), collapsed.get(1).getId(),
                "same line, so the identifiers must differ by ordinal");
    }

    @Test
    void aMethodWithoutLineNumbersStillReplacesItsBody() throws Exception {
        // spec: P2.4#I2 — a method compiled without debug info (-g:none) has no line number, so the
        // decision point used to be deferred to visitMaxs, by which the original body was already
        // emitted and the lattice constant appended as unreachable dead code — a phantom mutant that
        // kept the side effect. The decision now happens at the first instruction, so the body is
        // actually replaced.
        final String name = X1Fixture.class.getName();
        final byte[] bytes = stripLineNumbers(X1Fixture.class);
        final ClassByteArraySource source = candidate -> candidate.replace('/', '.').equals(name)
                ? Optional.of(bytes)
                : classBytes(candidate);

        final List<MutationDetails> found = mutantsOf(ZERO, name, source);
        assertEquals(1, found.size(), "the -g:none method still yields one mutant, got: " + found);

        final Class<?> mutated = define(name,
                mutater(ZERO, source).getMutation(found.get(0).getId()).getBytes());
        final Object receiver = instantiate(mutated);
        assertEquals(0, invokeInstance(receiver, "compute"), "the body must be replaced with zero, not 42");
        assertEquals(0, field(receiver, "counter"), "the side effect must be absent");
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final MethodMutatorFactory factory, final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(factory);
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final MethodMutatorFactory factory, final Class<?> fixture) {
        return mutater(factory, ScreeningMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static List<MutationDetails> mutantsOf(final MethodMutatorFactory factory, final String name,
            final ClassByteArraySource source) {
        return mutater(factory, source).findMutations(ClassName.fromString(name));
    }

    /** A fixture's bytes with every line number dropped, standing in for a {@code -g:none} compile. */
    private static byte[] stripLineNumbers(final Class<?> fixture) throws IOException {
        final byte[] original = classBytes(fixture.getName())
                .orElseThrow(() -> new IllegalStateException("fixture class is missing from the test classpath"));
        final ClassReader reader = new ClassReader(original);
        final ClassWriter writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name, final String desc,
                    final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9,
                        super.visitMethod(access, name, desc, signature, exceptions)) {
                    @Override
                    public void visitLineNumber(final int line, final Label start) {
                        // drop: the method has no line-number table
                    }
                };
            }
        }, 0);
        return writer.toByteArray();
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final MethodMutatorFactory factory, final Class<?> fixture,
            final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(factory, ScreeningMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Finds the single mutant for a named method and loads it, for fixtures with several methods. */
    private static Class<?> mutantClassFor(final MethodMutatorFactory factory, final Class<?> fixture,
            final String methodName) throws Exception {
        final List<MutationDetails> found = mutantsOf(factory, fixture);
        final MutationDetails details = found.stream()
                .filter(d -> methodName.equals(d.getMethod()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no mutant for method " + methodName + " in " + found));
        return mutantClass(factory, fixture, details);
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(ScreeningMutatorTest.class.getClassLoader()) {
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

    private static Object instantiate(final Class<?> type) throws Exception {
        final Constructor<?> ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static Object invokeInstance(final Object receiver, final String method) throws Exception {
        final Method target = receiver.getClass().getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(receiver);
    }

    private static Object field(final Object receiver, final String name) throws Exception {
        final Field f = receiver.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(receiver);
    }

    private static Object staticField(final Class<?> type, final String name) throws Exception {
        final Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = ScreeningMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isLine(final MutationDetails details, final String needle) {
        try {
            return sourceLineAt(details.getLineNumber()).contains(needle);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

final class X1Fixture {

    private int counter;

    private X1Fixture() {
    }

    int compute() {
        counter++;
        return 42;
    }
}

final class X2Fixture {

    static int counter;

    private X2Fixture() {
    }

    static void bump() {
        counter++;
    }
}

final class X3Fixture {

    private X3Fixture() {
    }

    static boolean run() {
        return true;
    }
}

final class X4Fixture {

    private X4Fixture() {
    }

    static int intValue() {
        return 7;
    }

    static long longValue() {
        return 7L;
    }

    static float floatValue() {
        return 7.5f;
    }

    static double doubleValue() {
        return 7.5d;
    }
}

final class X5Fixture {

    private X5Fixture() {
    }

    static String value() {
        return "hello";
    }
}

final class X6Fixture {

    private X6Fixture() {
    }

    static List<String> names() {
        return List.of("a", "b");
    }

    static Map<String, Integer> counts() {
        return Map.of("a", 1);
    }

    static Stream<String> stream() {
        return Stream.of("a", "b");
    }
}

final class X7Fixture {

    private X7Fixture() {
    }

    static Optional<String> present() {
        return Optional.of("x");
    }
}

final class XWidget {

    // a user-defined reference type outside the empty convention
}

final class X8Fixture {

    private X8Fixture() {
    }

    static XWidget make() {
        return new XWidget();
    }
}

final class X9Fixture {

    static int seeded;

    int instanceSeed;

    static {
        seeded = 1;
    }

    X9Fixture() {
        instanceSeed = 2;
    }

    static void doWork() {
        seeded = 3;
    }
}

abstract class X10Fixture {

    abstract int abstractMethod();

    native int nativeMethod();

    static int run() {
        return 1;
    }
}

final class X11Fixture {

    private X11Fixture() {
    }

    static int run() {
        return 0;
    }
}

final class X12Fixture {

    private X12Fixture() {
    }

    static int staticValue() {
        return 5;
    }

    int instanceValue() {
        return 5;
    }
}

class X13Base<T> {

    T self() {
        return null;
    }
}

final class X13Fixture extends X13Base<X13Fixture> {

    private X13Fixture() {
    }

    @Override
    X13Fixture self() {
        return this;
    }
}

final class X14Fixture {

    private X14Fixture() {
    }

    static Mono<String> mono() {
        return Mono.just("x");
    }

    static Flux<String> flux() {
        return Flux.just("x");
    }

    static Maybe<String> maybe() {
        return Maybe.just("x");
    }

    static Flowable<String> flowable() {
        return Flowable.just("x");
    }
}

final class I3Fixture {

    private I3Fixture() {
    }

    static Integer boxedInt() {
        return 42;
    }

    static Long boxedLong() {
        return 42L;
    }

    static Double boxedDouble() {
        return 42.5;
    }
}

final class I4Fixture {

    private I4Fixture() {
    }

    static int run() {
        int x = 0;
        for (int i = 0; i < 3; i++) {
            x += i;
        }
        return x;
    }
}

final class I5Fixture {

    private I5Fixture() {
    }

    static int firstMethod() {
        return 1;
    }

    static int secondMethod() {
        return 2;
    }
}

final class I5CollapsedFixture {

    private I5CollapsedFixture() {
    }

    static int a() { return 1; } static int b() { return 2; }
}

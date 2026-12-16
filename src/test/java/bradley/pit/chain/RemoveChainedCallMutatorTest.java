/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit.chain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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

/**
 * Blind acceptance tests for the chained-call removal operator, derived from
 * {@code docs/history/contracts/P2.3.md} only.
 *
 * <p>The two ids are two factories, not one id and a flag: the swap form
 * ({@link RemoveChainedCallMutator}) discards the argument but still evaluates it; the strict form
 * ({@link StrictRemoveChainedCallMutator}) deletes the argument so it is never evaluated. The
 * matched call site is an instance call whose descriptor return type equals its declaring owner
 * type. Mutants are enumerated with {@link Mutater#findMutations} and generated/loaded in a
 * throw-away class loader so the JVM verifier, not a hand-rolled check, decides legality.
 */
class RemoveChainedCallMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/chain/RemoveChainedCallMutatorTest.java";

    private static final MethodMutatorFactory SWAP = new RemoveChainedCallMutator();
    private static final MethodMutatorFactory STRICT = new StrictRemoveChainedCallMutator();

    @Test
    void removingAnOwnerTypedCallChangesTheResult() throws Exception {
        // spec: P2.3#O1, P2.3#I1, P2.3#I6 — removing builder.withX(5) must leave the default in a
        // stored field (the result differs), and must do so by deleting the call rather than by
        // keeping it and discarding its result: the continuation build() still runs on the receiver
        // (same shape, I1) and the field is never set (the call never runs, I6).
        final int baseline = (Integer) call(O1Fixture.class, "run");
        assertEquals(5, baseline, "the unmutated fixture must set the field via the chain");

        final int mutated = (Integer) call(mutantClass(SWAP, O1Fixture.class, only(mutantsOf(SWAP, O1Fixture.class))), "run");

        assertNotEquals(baseline, mutated, "removing the call must change the observable result");
        assertEquals(0, mutated, "the receiver is left on the stack, so build() sees the default");
    }

    @Test
    void removingANoOpCallIsIndistinguishable() throws Exception {
        // spec: P2.3#O2 — builder.withX(1) when the field already defaults to 1 is invisible, so the
        // mutant survives; it is still emitted (one per matched site) and cannot be killed.
        final int baseline = (Integer) call(O2Fixture.class, "run");
        assertEquals(1, baseline);

        final List<MutationDetails> found = mutantsOf(SWAP, O2Fixture.class);
        assertEquals(1, found.size(), "the site is still a matched site, got: " + found);

        final int mutated = (Integer) call(mutantClass(SWAP, O2Fixture.class, only(found)), "run");

        assertEquals(baseline, mutated, "setting a field to its current value is unobservable");
    }

    @Test
    void aStaticFactoryProducingTheOwnerTypeYieldsNoMutant() throws Exception {
        // spec: P2.3#O3, P2.3#I4 — BigInteger.valueOf returns BigInteger (the owner type) but is
        // INVOKESTATIC, so matching return-type-equals-owner alone must not emit a mutant for it;
        // the instance add call is the only site, and the static is left silently untouched.
        final List<MutationDetails> found = mutantsOf(SWAP, O3Fixture.class);

        assertEquals(1, found.size(), "only the instance add call mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".add("),
                "the single mutant must be the instance call, not the static factory");
    }

    @Test
    void aCallWhoseReturnTypeIsNotItsOwnersYieldsNoMutant() throws Exception {
        // spec: P2.3#O4, P2.3#I4 — String.length() returns int and Object.toString() returns String
        // (not Object), so matching on the receiver or the name alone would over-match; only the
        // owner-typed trim call is mutated, and the mismatches are left silently untouched.
        final List<MutationDetails> found = mutantsOf(SWAP, O4Fixture.class);

        assertEquals(1, found.size(), "only the trim call mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".trim("),
                "the single mutant must be the owner-typed call");
    }

    @Test
    void aStreamStageYieldsNoMutant() throws Exception {
        // spec: P2.3#O4 — Stream.map returns Stream<R> (a different element type), not the receiver's
        // own type; the erased descriptor alone cannot tell it from a self-typed builder, so the
        // fluent stream/reactive types owned by dedicated operators must not match. Only the
        // owner-typed trim call mutates.
        final List<MutationDetails> found = mutantsOf(SWAP, StreamStageFixture.class);

        assertEquals(1, found.size(), "only the trim call mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".trim("),
                "the single mutant must be the owner-typed call, not the Stream.map stage");
    }

    @Test
    void theSwapFormEvaluatesTheArgumentOnceTheStrictFormNever() throws Exception {
        // spec: P2.3#O5, P2.3#I6 — under the swap id the side-effecting argument runs once and the
        // call does not; under the strict id the argument is deleted so it never runs. The counter is
        // the observable, and neither id runs the call (the description field is never read back).
        final int swapCount = (Integer) call(
                mutantClass(SWAP, O5Fixture.class, only(mutantsOf(SWAP, O5Fixture.class))), "run");
        assertEquals(1, swapCount, "the swap form still evaluates the argument exactly once");

        final int strictCount = (Integer) call(
                mutantClass(STRICT, O5Fixture.class, only(mutantsOf(STRICT, O5Fixture.class))), "run");
        assertEquals(0, strictCount, "the strict form deletes the argument, so it never runs");
    }

    @Test
    void twoCallsOnDifferentLinesAreReportedAtTheirOwnLines() throws Exception {
        // spec: P2.3#O6, P2.3#I3 — two owner-typed calls on different lines must each be reported at
        // the line of its own call, not the enclosing method's first line.
        final List<MutationDetails> found = mutantsOf(SWAP, O6Fixture.class);
        assertEquals(2, found.size(), "one mutant per site, and there are two sites");

        final int first = found.get(0).getLineNumber();
        final int second = found.get(1).getLineNumber();
        assertNotEquals(first, second, "two calls on different lines must report different positions");
        assertTrue(sourceLineAt(first).contains(".trim("),
                "line " + first + " is not the trim call: " + sourceLineAt(first));
        assertTrue(sourceLineAt(second).contains(".toLowerCase("),
                "line " + second + " is not the toLowerCase call: " + sourceLineAt(second));
    }

    @Test
    void aBridgeMethodYieldsNoMutant() throws Exception {
        // spec: P2.3#O7 — a generic subclass's compiler-generated bridge is synthetic code the user
        // cannot edit; even though its delegated self() call is owner-typed, the mutant count must
        // exclude it and only the user-written trim call is mutated.
        assertTrue(Arrays.stream(O7Fixture.class.getDeclaredMethods()).anyMatch(Method::isBridge),
                "precondition: the fixture must actually contain a bridge method");

        final List<MutationDetails> found = mutantsOf(SWAP, O7Fixture.class);

        assertEquals(1, found.size(), "only the user-written method may be mutated, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".trim("),
                "the single mutant must be the trim call, not the bridge's self() call");
    }

    @Test
    void aReceiverMergedFromEitherBranchYieldsOneMutant() throws Exception {
        // spec: P2.3#O8, P2.3#I5 — the receiver comes from either branch of an if, so the stack shape
        // at the call must be established by analysis of the whole method rather than assumed empty;
        // the site must still yield one mutant, not zero.
        final List<MutationDetails> found = mutantsOf(SWAP, O8Fixture.class);

        assertEquals(1, found.size(), "a receiver assigned in both branches must still yield one mutant");
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains(".trim("),
                "the mutant must sit on the call after the join");
    }

    @Test
    void aFluentInterfaceCallAndAVirtualCallBothMutate() throws Exception {
        // spec: P2.3#O9 — an INVOKEINTERFACE call whose return type equals the interface (a fluent
        // step) and an INVOKEVIRTUAL owner-typed call must both be mutated; matching only
        // INVOKEVIRTUAL would silently skip the interface-based builder.
        final List<MutationDetails> found = mutantsOf(SWAP, O9Fixture.class);

        assertEquals(2, found.size(), "both the interface and the virtual call must mutate, got: " + found);
        assertTrue(found.stream().anyMatch(d -> isLine(d, ".step(")),
                "one mutant must be the fluent interface call, got: " + found);
        assertTrue(found.stream().anyMatch(d -> isLine(d, ".trim(")),
                "one mutant must be the virtual call, got: " + found);
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.3#I2 — a mutant must load and link; verification is the JVM's, and a VerifyError is
        // an operator defect, never a test finding. Both ids are exercised.
        for (final Class<?> fixture : List.of(O1Fixture.class, O5Fixture.class, O8Fixture.class, O9Fixture.class, MultiSlotFixture.class)) {
            for (final MethodMutatorFactory factory : List.of(SWAP, STRICT)) {
                final List<MutationDetails> found = mutantsOf(factory, fixture);
                assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
                for (final MutationDetails details : found) {
                    final Mutant mutant = mutater(factory, RemoveChainedCallMutatorTest::classBytes)
                            .getMutation(details.getId());
                    final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                    assertEquals(fixture.getName(), loaded.getName());
                    assertFalse(loaded.isInterface());
                }
            }
        }
    }

    @Test
    void mutantsOnOneLineAreDistinguishedByAStableOrdinal() throws Exception {
        // spec: P2.3#I3 — two mutants on one line are distinguished by a stable ordinal, so baselines
        // keyed on position do not flap.
        final List<MutationDetails> found = mutantsOf(SWAP, ChainedOrdinalFixture.class);

        assertEquals(2, found.size(), "both sites on the line must be reported");
        assertEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "precondition: both calls are on one line");
        assertNotEquals(found.get(0).getId(), found.get(1).getId(),
                "same line, so the identifiers must differ by ordinal");
    }

    @Test
    void removingACallWhoseArgumentsSpanMoreThanTwoSlotsPreservesTheReceiver() throws Exception {
        // spec: P2.3#I1, P2.3#I2 — accumulate(long, int) has three argument slots (long is two); the
        // swap form must drop all three and leave the receiver, not leave a stray slot that fails
        // verification. A single POP/POP2 reaches only one- and two-slot calls. Found by the S7
        // adversarial review, not in the original obligations.
        final long baseline = (Long) call(MultiSlotFixture.class, "run");
        assertEquals(50L, baseline, "the unmutated fixture must accumulate 10 * 5");

        final long mutated = (Long) call(
                mutantClass(SWAP, MultiSlotFixture.class, only(mutantsOf(SWAP, MultiSlotFixture.class))),
                "run");

        assertEquals(0L, mutated, "the receiver is left on the stack, so total() sees the unaccumulated default");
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
        return mutater(factory, RemoveChainedCallMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final MethodMutatorFactory factory, final Class<?> fixture,
            final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(factory, RemoveChainedCallMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(RemoveChainedCallMutatorTest.class.getClassLoader()) {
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
        try (InputStream in = RemoveChainedCallMutatorTest.class.getResourceAsStream("/" + resource)) {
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

final class O1Fixture {

    private int value;

    private O1Fixture() {
    }

    static int run() {
        return new O1Fixture().withValue(5).build();
    }

    O1Fixture withValue(final int v) {
        this.value = v;
        return this;
    }

    int build() {
        return value;
    }
}

final class O2Fixture {

    private int value = 1;

    private O2Fixture() {
    }

    static int run() {
        return new O2Fixture().withValue(1).build();
    }

    O2Fixture withValue(final int v) {
        this.value = v;
        return this;
    }

    int build() {
        return value;
    }
}

final class O3Fixture {

    private O3Fixture() {
    }

    static String run() {
        final BigInteger one = BigInteger.valueOf(1);
        final BigInteger two = one.add(BigInteger.ONE);
        return two.toString();
    }
}

final class O4Fixture {

    private O4Fixture() {
    }

    static String run() {
        final String s = " abc ";
        final int len = s.length();
        final Object o = s;
        final String ts = o.toString();
        return s.trim() + len + ts;
    }
}

final class StreamStageFixture {

    private StreamStageFixture() {
    }

    static String run() {
        final String s = " abc ".trim();
        final long n = Stream.of("a", "bb").map(String::length).count();
        return s + n;
    }
}

final class O5Fixture {

    private static int counter;

    private O5Fixture() {
    }

    static int run() {
        counter = 0;
        new O5Fixture().withDescription(computeDescription());
        return counter;
    }

    O5Fixture withDescription(final String d) {
        return this;
    }

    static String computeDescription() {
        counter++;
        return "desc";
    }
}

final class O6Fixture {

    private O6Fixture() {
    }

    static String run() {
        final String a = " AB ".trim();
        final String b = "CD".toLowerCase(Locale.ROOT);
        return a + b;
    }
}

class O7Base<T> {

    T self() {
        return null;
    }
}

final class O7Fixture extends O7Base<O7Fixture> {

    private O7Fixture() {
    }

    @Override
    O7Fixture self() {
        return this;
    }

    static String run() {
        return " X ".trim();
    }
}

final class O8Fixture {

    private O8Fixture() {
    }

    static String run() {
        final String receiver;
        if (System.currentTimeMillis() > 0L) {
            receiver = " AB ";
        } else {
            receiver = " CD ";
        }
        return receiver.trim();
    }
}

interface O9Fluent {

    O9Fluent step();
}

final class O9Impl implements O9Fluent {

    O9Impl() {
    }

    @Override
    public O9Fluent step() {
        return this;
    }
}

final class O9Fixture {

    private O9Fixture() {
    }

    static String run() {
        final O9Fluent f = new O9Impl();
        final O9Fluent g = f.step();
        final String s = " X ".trim();
        return String.valueOf(g) + s;
    }
}

final class ChainedOrdinalFixture {

    private ChainedOrdinalFixture() {
    }

    static String run() {
        return "A".trim() + "B".trim();
    }
}

final class MultiSlotFixture {

    private long total;

    private MultiSlotFixture() {
    }

    static long run() {
        return new MultiSlotFixture().accumulate(10L, 5).total();
    }

    MultiSlotFixture accumulate(final long amount, final int unit) {
        this.total += amount * unit;
        return this;
    }

    long total() {
        return total;
    }
}

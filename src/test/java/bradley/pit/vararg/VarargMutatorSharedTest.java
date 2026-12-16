/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.vararg;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Blind acceptance tests for the P2.9 rows that both {@code REMOVE_LAST_VARARG} and
 * {@code ADD_LAST_VARARG} share (O5-O15), derived from {@code docs/history/contracts/P2.9.md} only. The two
 * factories are driven together where a row is about the pair's behaviour on the same site, and
 * separately where the direction of the ±1 matters.
 */
class VarargMutatorSharedTest extends VarargMutatorHarness {

    @Test
    void anExplicitTrailingArrayLiteralMatchesBothOperators() throws Exception {
        // spec: P2.9#O5 — an explicit trailing array literal f(new T[]{a,b}) is
        // bytecode-indistinguishable from the varargs form, so each operator emits one mutant.
        final String baseline = (String) call(ExplicitArrayLiteralFixture.class, "run");
        assertEquals("a,b", baseline, "the unmutated fixture forwards two elements");

        final List<MutationDetails> removed = mutantsOf(ExplicitArrayLiteralFixture.class, REMOVE);
        assertEquals(1, removed.size(), "O5: expected one REMOVE mutant, got: " + removed);
        assertEquals("a",
                (String) call(mutantClass(ExplicitArrayLiteralFixture.class, only(removed), REMOVE), "run"),
                "REMOVE drops the last element");

        final List<MutationDetails> added = mutantsOf(ExplicitArrayLiteralFixture.class, ADD);
        assertEquals(1, added.size(), "O5: expected one ADD mutant, got: " + added);
        assertEquals("a,b,b",
                (String) call(mutantClass(ExplicitArrayLiteralFixture.class, only(added), ADD), "run"),
                "ADD duplicates the last element");
    }

    @Test
    void aZeroTrailingCallAlongsideAOneElementCallYieldsOnlyTheOneElementsMutants() throws Exception {
        // spec: P2.9#O6, P2.9#I4 — f() with zero trailing elements is an empty inline array (N=0) and
        // is left untouched; only the one-element call beside it contributes a mutant per operator.
        final List<MutationDetails> found = mutantsOf(ZeroTrailingFixture.class, REMOVE, ADD);
        assertEquals(2, found.size(),
                "O6: zero-trailing call yields no mutant, so only the one-element call's two remain, got: "
                        + found);
    }

    @Test
    void aNonArrayTrailingArgumentYieldsNoMutant() throws Exception {
        // spec: P2.9#O8, P2.9#I4 — a call whose last argument is a scalar/reference (not an array)
        // is left untouched; only the varargs array call beside it mutates.
        final List<MutationDetails> found = mutantsOf(NonArrayTrailingFixture.class, REMOVE, ADD);
        assertEquals(2, found.size(),
                "O8: the scalar call yields no mutant, so only the array call's two remain, got: "
                        + found);
    }

    @Test
    void anInlineArrayInANonTrailingPositionYieldsNoMutant() throws Exception {
        // spec: P2.9#O9, P2.9#I4 — an inline array that is not the last argument is left untouched,
        // even though it is the same bytecode shape as a trailing array.
        final List<MutationDetails> found = mutantsOf(NonTrailingArrayFixture.class, REMOVE, ADD);
        assertEquals(0, found.size(),
                "O9: the array is the first of two arguments, so no mutant is emitted, got: " + found);
    }

    @Test
    void aTrailingArrayPassedByReferenceYieldsNoMutant() throws Exception {
        // spec: P2.9#O10, P2.9#I4 — a trailing array held in a variable (built elsewhere) is not an
        // inline literal, so it is left untouched; only the inline literal beside it mutates.
        final List<MutationDetails> found = mutantsOf(PrebuiltArrayFixture.class, REMOVE, ADD);
        assertEquals(2, found.size(),
                "O10: the by-reference array yields no mutant, so only the inline literal's two remain, got: "
                        + found);
    }

    @Test
    void aLengthBeyondTheIconstRangeIsStillPerturbedByOne() throws Exception {
        // spec: P2.9#O13 — a length loaded by bipush/sipush/ldc (not iconst_0..iconst_5) is still
        // matched and the ±1 constant emitted correctly, one mutant per operator.
        final List<MutationDetails> removed = mutantsOf(LargeArrayFixture.class, REMOVE);
        assertEquals(1, removed.size(), "O13: expected one REMOVE mutant, got: " + removed);
        assertEquals(7,
                (Integer) call(mutantClass(LargeArrayFixture.class, only(removed), REMOVE), "run"),
                "8 elements minus one is 7");

        final List<MutationDetails> added = mutantsOf(LargeArrayFixture.class, ADD);
        assertEquals(1, added.size(), "O13: expected one ADD mutant, got: " + added);
        assertEquals(9,
                (Integer) call(mutantClass(LargeArrayFixture.class, only(added), ADD), "run"),
                "8 elements plus one is 9");
    }

    @Test
    void instanceAndInterfaceDispatchAreBothMatched() throws Exception {
        // spec: P2.9#O14 — a non-invokestatic call (invokevirtual / invokeinterface) with a trailing
        // inline array is matched, one mutant per operator, not just static calls.
        for (final Class<?> fixture : List.of(InstanceDispatchFixture.class, InterfaceDispatchFixture.class)) {
            final List<MutationDetails> removed = mutantsOf(fixture, REMOVE);
            assertEquals(1, removed.size(),
                    "O14: one REMOVE mutant for " + fixture.getSimpleName() + ", got: " + removed);
            final List<MutationDetails> added = mutantsOf(fixture, ADD);
            assertEquals(1, added.size(),
                    "O14: one ADD mutant for " + fixture.getSimpleName() + ", got: " + added);
        }
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.9#O15, P2.9#I1 — each mutant emits a valid array of the same type and passes the
        // JVM verifier when loaded; a VerifyError is an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(
                ExplicitArrayLiteralFixture.class, ZeroTrailingFixture.class,
                NonArrayTrailingFixture.class, PrebuiltArrayFixture.class, LargeArrayFixture.class,
                InstanceDispatchFixture.class, InterfaceDispatchFixture.class)) {
            // each factory separately, so each operator's mutants are asserted in isolation.
            assertEveryMutantVerifies(fixture, REMOVE);
            assertEveryMutantVerifies(fixture, ADD);
        }
    }

    @Test
    void anUpCastWrappedArrayLiteralIsStillMatched() throws Exception {
        // spec: P2.9#O16 — a checkcast between the array and the call (an explicit up-cast) is
        // tolerated: the mutation applies to the array literal, the cast is left in place.
        final int baseline = (Integer) call(UpCastFixture.class, "run");
        assertEquals(2, baseline, "the unmutated fixture forwards two elements through the cast");

        final List<MutationDetails> removed = mutantsOf(UpCastFixture.class, REMOVE);
        assertEquals(1, removed.size(), "O16: expected one REMOVE mutant, got: " + removed);
        assertEquals(1,
                (Integer) call(mutantClass(UpCastFixture.class, only(removed), REMOVE), "run"),
                "REMOVE drops the last element through the cast");

        final List<MutationDetails> added = mutantsOf(UpCastFixture.class, ADD);
        assertEquals(1, added.size(), "O16: expected one ADD mutant, got: " + added);
        assertEquals(3,
                (Integer) call(mutantClass(UpCastFixture.class, only(added), ADD), "run"),
                "ADD duplicates the last element through the cast");
    }

    @Test
    void aNestedArrayElementYieldsNoMutant() throws Exception {
        // spec: P2.9 non-goal — a nested inline array as an element value is a nested inline
        // construction and out of scope; it yields a diagnostic, not a mutant.
        final List<MutationDetails> found = mutantsOf(NestedArrayElementFixture.class, REMOVE, ADD);
        assertEquals(0, found.size(),
                "a nested array element is out of scope, so no mutant, got: " + found);
    }
}

final class ExplicitArrayLiteralFixture {

    private ExplicitArrayLiteralFixture() {
    }

    static String run() {
        return sink(new String[] {"a", "b"});
    }

    static String sink(final String... args) {
        return String.join(",", args);
    }
}

final class ZeroTrailingFixture {

    private ZeroTrailingFixture() {
    }

    static int run() {
        return sink() * 100 + sink("a");
    }

    static int sink(final String... args) {
        return args.length;
    }
}

final class NonArrayTrailingFixture {

    private NonArrayTrailingFixture() {
    }

    static int run() {
        return scalarCall("plain") + sink("x", "y");
    }

    static int scalarCall(final String value) {
        return value.length();
    }

    static int sink(final String... args) {
        return args.length;
    }
}

final class NonTrailingArrayFixture {

    private NonTrailingArrayFixture() {
    }

    static int run() {
        return two(new String[] {"a", "b"}, "tail");
    }

    static int two(final String[] head, final String tail) {
        return head.length + tail.length();
    }
}

final class PrebuiltArrayFixture {

    private PrebuiltArrayFixture() {
    }

    static int run() {
        final String[] prebuilt = {"a", "b"};
        return sink(prebuilt) + sink("c", "d");
    }

    static int sink(final String... args) {
        return args.length;
    }
}

final class LargeArrayFixture {

    private LargeArrayFixture() {
    }

    static int run() {
        return sink("a", "b", "c", "d", "e", "f", "g", "h");
    }

    static int sink(final String... args) {
        return args.length;
    }
}

final class VarargCounter {

    int count(final String... args) {
        return args.length;
    }
}

final class InstanceDispatchFixture {

    private InstanceDispatchFixture() {
    }

    static int run() {
        return new VarargCounter().count("a", "b");
    }
}

interface VarargSink {

    int count(String... args);
}

final class VarargSinkImpl implements VarargSink {

    @Override
    public int count(final String... args) {
        return args.length;
    }
}

final class InterfaceDispatchFixture {

    private InterfaceDispatchFixture() {
    }

    static int run() {
        final VarargSink sink = new VarargSinkImpl();
        return sink.count("a", "b");
    }
}

final class UpCastFixture {

    private UpCastFixture() {
    }

    static int run() {
        return sink((Object[]) new String[]{"a", "b"});
    }

    static int sink(final Object... args) {
        return args.length;
    }
}

final class NestedArrayElementFixture {

    private NestedArrayElementFixture() {
    }

    static int run() {
        return sink(new Object[]{"a", new int[]{1, 2, 3}});
    }

    static int sink(final Object... args) {
        return args.length;
    }
}

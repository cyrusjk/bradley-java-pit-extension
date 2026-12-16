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
 * Blind acceptance tests for {@code REMOVE_LAST_VARARG}, derived from {@code docs/history/contracts/P2.9.md}
 * only. Each test drives the engine with the remove factory and observes the callee's view of the
 * trailing array (its length and elements) so a one-shorter array kills the mutant.
 */
class RemoveLastVarargMutatorTest extends VarargMutatorHarness {

    @Test
    void referenceVarargsDropsTheLastElement() throws Exception {
        // spec: P2.9#O1, P2.9#I2, P2.9#I3 — a reference varargs call f(a,b,c) yields exactly one
        // mutant whose callee receives one fewer element, with the earlier elements keeping their
        // values and positions (only the last store block and the length change).
        final String baseline = (String) call(RemoveReferenceFixture.class, "run");
        assertEquals("a,b,c", baseline, "the unmutated fixture forwards three elements");

        final List<MutationDetails> found = mutantsOf(RemoveReferenceFixture.class, REMOVE);
        assertEquals(1, found.size(), "O1: expected one REMOVE mutant, got: " + found);

        final String mutated = (String) call(
                mutantClass(RemoveReferenceFixture.class, only(found), REMOVE), "run");
        assertEquals("a,b", mutated, "the last element is dropped, the earlier ones preserved");
    }

    @Test
    void primitiveVarargsDropsTheLastElement() throws Exception {
        // spec: P2.9#O2 — an int... call is the newarray/iastore shape; dropping the last element
        // must be handled, not just the anewarray reference shape.
        final int baseline = (Integer) call(RemovePrimitiveFixture.class, "run");
        assertEquals(6, baseline, "the unmutated fixture sums 1+2+3");

        final List<MutationDetails> found = mutantsOf(RemovePrimitiveFixture.class, REMOVE);
        assertEquals(1, found.size(), "O2: expected one REMOVE mutant, got: " + found);

        final int mutated = (Integer) call(
                mutantClass(RemovePrimitiveFixture.class, only(found), REMOVE), "run");
        assertEquals(3, mutated, "the last int is dropped, leaving 1+2");
    }

    @Test
    void aSingleTrailingElementDropsToAnEmptyArray() throws Exception {
        // spec: P2.9#O7 — a trailing array with exactly one element becomes a zero-length array of
        // the same type; the element is dropped and the length becomes 0, not a dangling 1-length
        // slot.
        final int baseline = (Integer) call(RemoveSingleElementFixture.class, "run");
        assertEquals(1, baseline, "the unmutated fixture forwards one element");

        final List<MutationDetails> found = mutantsOf(RemoveSingleElementFixture.class, REMOVE);
        assertEquals(1, found.size(), "O7: expected one REMOVE mutant, got: " + found);

        final int mutated = (Integer) call(
                mutantClass(RemoveSingleElementFixture.class, only(found), REMOVE), "run");
        assertEquals(0, mutated, "the single element is dropped to a zero-length array");
    }

    @Test
    void removingTheLastElementSkipsItsSideEffect() throws Exception {
        // spec: P2.9#O11, P2.9#I5 — the last element's evaluation is deleted, so a side-effecting
        // trailing expression is not evaluated in the mutant (zero calls, never "kept on the stack").
        final int baseline = (Integer) call(RemoveSideEffectFixture.class, "run");
        assertEquals(1, baseline, "the unmutated fixture evaluates the trailing probe once");

        final List<MutationDetails> found = mutantsOf(RemoveSideEffectFixture.class, REMOVE);
        assertEquals(1, found.size(), "O11: expected one REMOVE mutant, got: " + found);

        final int mutated = (Integer) call(
                mutantClass(RemoveSideEffectFixture.class, only(found), REMOVE), "run");
        assertEquals(0, mutated, "the dropped element is never evaluated");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.9#O15, P2.9#I1 — each mutant emits a valid array of the same type and passes the
        // JVM verifier when loaded; a VerifyError is an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(
                RemoveReferenceFixture.class, RemovePrimitiveFixture.class,
                RemoveSingleElementFixture.class, RemoveSideEffectFixture.class)) {
            // each factory separately, so each operator's mutants are asserted in isolation.
            assertEveryMutantVerifies(fixture, REMOVE);
            assertEveryMutantVerifies(fixture, ADD);
        }
    }
}

final class RemoveReferenceFixture {

    private RemoveReferenceFixture() {
    }

    static String run() {
        return sink("a", "b", "c");
    }

    static String sink(final String... args) {
        return String.join(",", args);
    }
}

final class RemovePrimitiveFixture {

    private RemovePrimitiveFixture() {
    }

    static int run() {
        return sum(1, 2, 3);
    }

    static int sum(final int... xs) {
        int total = 0;
        for (final int x : xs) {
            total += x;
        }
        return total;
    }
}

final class RemoveSingleElementFixture {

    private RemoveSingleElementFixture() {
    }

    static int run() {
        return sink("a");
    }

    static int sink(final String... args) {
        return args.length;
    }
}

final class RemoveSideEffectFixture {

    private static int calls;

    private RemoveSideEffectFixture() {
    }

    static int run() {
        calls = 0;
        sink("a", probe());
        return calls;
    }

    static String probe() {
        calls++;
        return "b";
    }

    static void sink(final String... args) {
        // the callee's view of the array is irrelevant; the probe count is the observable
    }
}

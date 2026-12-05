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
 * Blind acceptance tests for {@code ADD_LAST_VARARG}, derived from {@code docs/contracts/P2.9.md}
 * only. Each test drives the engine with the add factory and observes the callee's view of the
 * trailing array (its length and the duplicated last element) so a one-longer array kills the mutant.
 */
class AddLastVarargMutatorTest extends VarargMutatorHarness {

    @Test
    void referenceVarargsDuplicatesTheLastElement() throws Exception {
        // spec: P2.9#O3, P2.9#I2, P2.9#I3 — a reference varargs call f(a,b) yields exactly one mutant
        // whose callee receives one more element, the last one duplicated, with the earlier elements
        // keeping their values and positions.
        final String baseline = (String) call(AddReferenceFixture.class, "run");
        assertEquals("a,b", baseline, "the unmutated fixture forwards two elements");

        final List<MutationDetails> found = mutantsOf(AddReferenceFixture.class, ADD);
        assertEquals(1, found.size(), "O3: expected one ADD mutant, got: " + found);

        final String mutated = (String) call(
                mutantClass(AddReferenceFixture.class, only(found), ADD), "run");
        assertEquals("a,b,b", mutated, "the last element is appended once, not the whole array");
    }

    @Test
    void primitiveVarargsDuplicatesTheLastElement() throws Exception {
        // spec: P2.9#O4 — an int... call is the newarray/iastore shape; appending a copy of the last
        // element must be handled, not just the anewarray reference shape.
        final int baseline = (Integer) call(AddPrimitiveFixture.class, "run");
        assertEquals(6, baseline, "the unmutated fixture sums 1+2+3");

        final List<MutationDetails> found = mutantsOf(AddPrimitiveFixture.class, ADD);
        assertEquals(1, found.size(), "O4: expected one ADD mutant, got: " + found);

        final int mutated = (Integer) call(
                mutantClass(AddPrimitiveFixture.class, only(found), ADD), "run");
        assertEquals(9, mutated, "the last int is duplicated, giving 1+2+3+3");
    }

    @Test
    void addingACopyOfTheLastElementReevaluatesItsSideEffect() throws Exception {
        // spec: P2.9#O12, P2.9#I5 — the copy re-emits the last element's value-producing instructions,
        // so a side-effecting trailing expression runs twice, not once from a reused stored value.
        final int baseline = (Integer) call(AddSideEffectFixture.class, "run");
        assertEquals(1, baseline, "the unmutated fixture evaluates the trailing probe once");

        final List<MutationDetails> found = mutantsOf(AddSideEffectFixture.class, ADD);
        assertEquals(1, found.size(), "O12: expected one ADD mutant, got: " + found);

        final int mutated = (Integer) call(
                mutantClass(AddSideEffectFixture.class, only(found), ADD), "run");
        assertEquals(2, mutated, "the duplicated element is re-evaluated, running the probe twice");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.9#O15, P2.9#I1 — each mutant emits a valid array of the same type and passes the
        // JVM verifier when loaded; a VerifyError is an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(
                AddReferenceFixture.class, AddPrimitiveFixture.class, AddSideEffectFixture.class)) {
            // one buffering mutator per run: drive each factory separately (corpus README, P1.5 A3).
            assertEveryMutantVerifies(fixture, REMOVE);
            assertEveryMutantVerifies(fixture, ADD);
        }
    }
}

final class AddReferenceFixture {

    private AddReferenceFixture() {
    }

    static String run() {
        return sink("a", "b");
    }

    static String sink(final String... args) {
        return String.join(",", args);
    }
}

final class AddPrimitiveFixture {

    private AddPrimitiveFixture() {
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

final class AddSideEffectFixture {

    private static int calls;

    private AddSideEffectFixture() {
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

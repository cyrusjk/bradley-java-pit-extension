/* SPDX-License-Identifier: Apache-2.0 */
package bradley.pit.predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Blind acceptance tests for {@code REMOVE_PREDICATE_NEGATION}, derived from
 * {@code docs/history/contracts/P2.8.md} only. The negation is removed: the receiver ({@code negate}) or
 * the argument ({@code not}) becomes the result.
 */
class RemovePredicateNegationMutatorTest extends PredicateMutatorHarness {

    @Test
    void anInstanceNegateIsUnNegated() throws Exception {
        // spec: P2.8#O1, P2.8#I1 — negate() is removed, so the result equals the un-negated p; the
        // mutation is type-preserving (a Predicate stays a Predicate).
        final boolean baseline = (Boolean) call(NegationRow1Fixture.class, "run");
        assertFalse(baseline, "negate() of a predicate true for 5 rejects 5");

        final List<MutationDetails> found = mutantsOf(NegationRow1Fixture.class,
                new RemovePredicateNegationMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(NegationRow1Fixture.class, only(found), new RemovePredicateNegationMutator()),
                "run");

        assertTrue(mutated, "the un-negated predicate accepts 5");
    }

    @Test
    void aStaticNotIsUnNegated() throws Exception {
        // spec: P2.8#O2 — the static Predicate.not(x) form is handled by the same id: the argument x
        // becomes the result.
        final boolean baseline = (Boolean) call(NegationRow2Fixture.class, "run");
        assertFalse(baseline, "not(p) of a predicate true for 5 rejects 5");

        final List<MutationDetails> found = mutantsOf(NegationRow2Fixture.class,
                new RemovePredicateNegationMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(NegationRow2Fixture.class, only(found), new RemovePredicateNegationMutator()),
                "run");

        assertTrue(mutated, "the un-negated predicate accepts 5");
    }

    @Test
    void aNotAndANegateOnOneChainYieldTwoMutants() throws Exception {
        // spec: P2.8#O13, P2.8#I2 — the two negation forms are distinct sites: one mutant per site,
        // not one mutant un-negating both.
        final List<?> baseline = (List<?>) call(NegationRow13Fixture.class, "run");
        assertEquals(List.of(false, false), baseline, "both negations reject 5");

        final List<MutationDetails> found = mutantsOf(NegationRow13Fixture.class,
                new RemovePredicateNegationMutator());
        assertEquals(2, found.size(), "one mutant per negation site, got: " + found);

        final List<?> first = (List<?>) call(
                mutantClass(NegationRow13Fixture.class, found.get(0), new RemovePredicateNegationMutator()),
                "run");
        final List<?> second = (List<?>) call(
                mutantClass(NegationRow13Fixture.class, found.get(1), new RemovePredicateNegationMutator()),
                "run");

        assertTrue(first.contains(true), "the first mutant un-negates a site, got: " + first);
        assertTrue(second.contains(true), "the second mutant un-negates a site, got: " + second);
        assertTrue(List.of(first, second).contains(List.of(true, false)),
                "one mutant un-negates the instance negate() form");
        assertTrue(List.of(first, second).contains(List.of(false, true)),
                "one mutant un-negates the static not() form");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.8#I1 — a mutant is type-preserving and passes the JVM verifier; removing a negation
        // never changes the result type (always a Predicate).
        assertEveryMutantVerifies(NegationRow1Fixture.class, new RemovePredicateNegationMutator());
        assertEveryMutantVerifies(NegationRow2Fixture.class, new RemovePredicateNegationMutator());
        assertEveryMutantVerifies(NegationRow13Fixture.class, new RemovePredicateNegationMutator());
    }
}

final class NegationRow1Fixture {

    private NegationRow1Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> p = i -> i > 0;
        return p.negate().test(5);
    }
}

final class NegationRow2Fixture {

    private NegationRow2Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> p = i -> i > 0;
        return Predicate.not(p).test(5);
    }
}

final class NegationRow13Fixture {

    private NegationRow13Fixture() {
    }

    static List<Boolean> run() {
        final Predicate<Integer> p = i -> i > 0;
        final boolean negated = p.negate().test(5);
        final boolean notted = Predicate.not(p).test(5);
        return List.of(negated, notted);
    }
}

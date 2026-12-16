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
 * Blind acceptance tests for {@code SWAP_PREDICATE_OR} and {@code SWAP_PREDICATE_AND}, derived from
 * {@code docs/history/contracts/P2.8.md} only. The combinator's method name is rewritten (or&lt;-&gt;and); the
 * receiver, argument and the call itself are unchanged.
 */
class SwapPredicateMutatorTest extends PredicateMutatorHarness {

    @Test
    void anOrSiteIsSwappedToAnd() throws Exception {
        // spec: P2.8#O6, P2.8#I3 — a.or(b) becomes a.and(b): an input accepted by exactly one of a, b
        // (a true, b false) flips to rejected; the call still runs, it is not a removal.
        final boolean baseline = (Boolean) call(SwapOrRow6Fixture.class, "run");
        assertTrue(baseline, "or accepts where a alone accepts");

        final List<MutationDetails> found = mutantsOf(SwapOrRow6Fixture.class,
                new SwapPredicateOrMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(SwapOrRow6Fixture.class, only(found), new SwapPredicateOrMutator()), "run");

        assertFalse(mutated, "and rejects where b rejects");
    }

    @Test
    void anAndSiteIsSwappedToOr() throws Exception {
        // spec: P2.8#O7, P2.8#I3 — a.and(b) becomes a.or(b): an input accepted by exactly one of a, b
        // flips to accepted; the call still runs, it is not a removal.
        final boolean baseline = (Boolean) call(SwapAndRow7Fixture.class, "run");
        assertFalse(baseline, "and rejects where b rejects");

        final List<MutationDetails> found = mutantsOf(SwapAndRow7Fixture.class,
                new SwapPredicateAndMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(SwapAndRow7Fixture.class, only(found), new SwapPredicateAndMutator()), "run");

        assertTrue(mutated, "or accepts where a alone accepts");
    }

    @Test
    void theTwoSwapDirectionsAreDistinctMutants() throws Exception {
        // spec: P2.8#O8, P2.8#I6 — a fixture with one and site and one or site yields two mutants
        // carrying the two distinct swap ids; SWAP_PREDICATE_OR rewrites only the or, SWAP_PREDICATE_AND
        // only the and.
        final List<?> baseline = (List<?>) call(BothSwapRow8Fixture.class, "run");
        assertEquals(List.of(true, false), baseline);

        final List<MutationDetails> found = mutantsOf(BothSwapRow8Fixture.class,
                new SwapPredicateOrMutator(), new SwapPredicateAndMutator());
        assertEquals(2, found.size(), "one mutant per site, got: " + found);
        assertTrue(found.stream().anyMatch(d -> isId(d, SwapPredicateOrMutator.ID)),
                "one mutant is the or-swap");
        assertTrue(found.stream().anyMatch(d -> isId(d, SwapPredicateAndMutator.ID)),
                "one mutant is the and-swap");

        final MutationDetails orSwap = found.stream()
                .filter(d -> isId(d, SwapPredicateOrMutator.ID)).findFirst().orElseThrow();
        final MutationDetails andSwap = found.stream()
                .filter(d -> isId(d, SwapPredicateAndMutator.ID)).findFirst().orElseThrow();

        final List<?> fromOr = (List<?>) call(
                mutantClass(BothSwapRow8Fixture.class, orSwap,
                        new SwapPredicateOrMutator(), new SwapPredicateAndMutator()),
                "run");
        final List<?> fromAnd = (List<?>) call(
                mutantClass(BothSwapRow8Fixture.class, andSwap,
                        new SwapPredicateOrMutator(), new SwapPredicateAndMutator()),
                "run");

        assertEquals(List.of(false, false), fromOr, "or->and flips the or result");
        assertEquals(List.of(true, true), fromAnd, "and->or flips the and result");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.8#I1 — a mutant is type-preserving and passes the JVM verifier; swapping a
        // combinator never changes the result type (always a Predicate).
        assertEveryMutantVerifies(SwapOrRow6Fixture.class, new SwapPredicateOrMutator());
        assertEveryMutantVerifies(SwapAndRow7Fixture.class, new SwapPredicateAndMutator());
        assertEveryMutantVerifies(BothSwapRow8Fixture.class, new SwapPredicateOrMutator(),
                new SwapPredicateAndMutator());
    }
}

final class SwapOrRow6Fixture {

    private SwapOrRow6Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 0;
        return a.or(b).test(5);
    }
}

final class SwapAndRow7Fixture {

    private SwapAndRow7Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 0;
        return a.and(b).test(5);
    }
}

final class BothSwapRow8Fixture {

    private BothSwapRow8Fixture() {
    }

    static List<Boolean> run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 0;
        final boolean orr = a.or(b).test(5);
        final boolean andd = a.and(b).test(5);
        return List.of(orr, andd);
    }
}

/* SPDX-License-Identifier: Apache-2.0 */
package bradley.pit.predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Blind acceptance tests for {@code REMOVE_PREDICATE_AND} and {@code REMOVE_PREDICATE_OR}, derived
 * from {@code docs/history/contracts/P2.8.md} only. The clause is removed: the receiver becomes the result,
 * the argument's value is discarded while its evaluation is preserved.
 */
class RemovePredicateAndOrMutatorTest extends PredicateMutatorHarness {

    @Test
    void anAndClauseIsDroppedInFavourOfTheReceiver() throws Exception {
        // spec: P2.8#O3, P2.8#I1 — a.and(b) becomes a: an input accepted by a but rejected by b flips
        // to accepted.
        final boolean baseline = (Boolean) call(AndRemovalRow3Fixture.class, "run");
        assertFalse(baseline, "a.and(b) rejects an input b rejects");

        final List<MutationDetails> found = mutantsOf(AndRemovalRow3Fixture.class,
                new RemovePredicateAndMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(AndRemovalRow3Fixture.class, only(found), new RemovePredicateAndMutator()),
                "run");

        assertTrue(mutated, "a alone accepts the input");
    }

    @Test
    void anOrClauseIsDroppedInFavourOfTheReceiver() throws Exception {
        // spec: P2.8#O4, P2.8#I1 — a.or(b) becomes a: a region where only b accepts flips to rejected.
        final boolean baseline = (Boolean) call(OrRemovalRow4Fixture.class, "run");
        assertTrue(baseline, "a.or(b) accepts where only b accepts");

        final List<MutationDetails> found = mutantsOf(OrRemovalRow4Fixture.class,
                new RemovePredicateOrMutator());
        final boolean mutated = (Boolean) call(
                mutantClass(OrRemovalRow4Fixture.class, only(found), new RemovePredicateOrMutator()),
                "run");

        assertFalse(mutated, "a alone rejects the input");
    }

    @Test
    void theArgumentIsStillEvaluatedWhenAnAndClauseIsRemoved() throws Exception {
        // spec: P2.8#O5, P2.8#I4 — the argument's evaluation (its side effect and call order) still
        // happens; only its value is dropped.
        final List<?> baseline = (List<?>) call(AndSideEffectRow5Fixture.class, "run");
        assertEquals(List.of("make:a", "probe"), baseline.subList(0, 2),
                "probe() runs once, after the receiver");

        final List<MutationDetails> found = mutantsOf(AndSideEffectRow5Fixture.class,
                new RemovePredicateAndMutator());
        final List<?> mutated = (List<?>) call(
                mutantClass(AndSideEffectRow5Fixture.class, only(found), new RemovePredicateAndMutator()),
                "run");

        assertEquals(baseline.subList(0, 2), mutated.subList(0, 2),
                "the side effect and order are preserved by the removal");
    }

    @Test
    void aChainYieldsOneIndependentMutantPerCombinator() throws Exception {
        // spec: P2.8#O9, P2.8#I2 — a.and(b).or(c) yields two mutants: one removing the and, one
        // removing the or, each independently.
        final List<?> baseline = (List<?>) call(ChainRemovalRow9Fixture.class, "run");
        assertEquals(List.of(false, true), baseline);

        final List<MutationDetails> found = mutantsOf(ChainRemovalRow9Fixture.class,
                new RemovePredicateAndMutator(), new RemovePredicateOrMutator());
        assertEquals(2, found.size(), "one mutant per combinator site, got: " + found);
        assertTrue(found.stream().anyMatch(d -> isId(d, RemovePredicateAndMutator.ID)),
                "one mutant removes the and");
        assertTrue(found.stream().anyMatch(d -> isId(d, RemovePredicateOrMutator.ID)),
                "one mutant removes the or");

        final MutationDetails andRemoval = found.stream()
                .filter(d -> isId(d, RemovePredicateAndMutator.ID)).findFirst().orElseThrow();
        final MutationDetails orRemoval = found.stream()
                .filter(d -> isId(d, RemovePredicateOrMutator.ID)).findFirst().orElseThrow();

        final List<?> fromAnd = (List<?>) call(
                mutantClass(ChainRemovalRow9Fixture.class, andRemoval,
                        new RemovePredicateAndMutator(), new RemovePredicateOrMutator()),
                "run");
        final List<?> fromOr = (List<?>) call(
                mutantClass(ChainRemovalRow9Fixture.class, orRemoval,
                        new RemovePredicateAndMutator(), new RemovePredicateOrMutator()),
                "run");

        assertEquals(List.of(true, true), fromAnd, "removing the and leaves a.or(c)");
        assertEquals(List.of(false, false), fromOr, "removing the or leaves a.and(b)");
    }

    @Test
    void aBiPredicateAndIsLeftSilentlyUntouched() throws Exception {
        // spec: P2.8#O10, P2.8#I5 — BiPredicate.and has a different owner and descriptor, so it is not
        // a Predicate.and site and yields no mutant.
        final List<MutationDetails> found = mutantsOf(BiPredicateRow10Fixture.class,
                new RemovePredicateAndMutator());

        assertEquals(1, found.size(), "only the Predicate.and site mutates, got: " + found);
    }

    @Test
    void anInterfaceTypedReceiverIsTheMatchedForm() throws Exception {
        // spec: P2.8#O11, P2.8#I5 — a Predicate-typed variable dispatches through the interface, and
        // that is the matched form.
        final List<MutationDetails> found = mutantsOf(InterfaceReceiverRow11Fixture.class,
                new RemovePredicateAndMutator());

        assertEquals(1, found.size(), "the interface dispatch is matched, got: " + found);
    }

    @Test
    void anIsEqualFactoryIsNotAMutationSite() throws Exception {
        // spec: P2.8#O12, P2.8#I5 — Predicate.isEqual is a static factory, not a combinator, and is
        // left untouched; only the real combinator mutates.
        final List<MutationDetails> found = mutantsOf(IsEqualRow12Fixture.class,
                new RemovePredicateAndMutator());

        assertEquals(1, found.size(), "only the and combinator mutates, got: " + found);
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.8#I1 — a mutant is type-preserving and passes the JVM verifier; removing a clause
        // never changes the result type (always a Predicate).
        assertEveryMutantVerifies(AndRemovalRow3Fixture.class, new RemovePredicateAndMutator());
        assertEveryMutantVerifies(OrRemovalRow4Fixture.class, new RemovePredicateOrMutator());
        assertEveryMutantVerifies(AndSideEffectRow5Fixture.class, new RemovePredicateAndMutator());
        assertEveryMutantVerifies(ChainRemovalRow9Fixture.class, new RemovePredicateAndMutator(),
                new RemovePredicateOrMutator());
        assertEveryMutantVerifies(BiPredicateRow10Fixture.class, new RemovePredicateAndMutator());
        assertEveryMutantVerifies(InterfaceReceiverRow11Fixture.class, new RemovePredicateAndMutator());
        assertEveryMutantVerifies(IsEqualRow12Fixture.class, new RemovePredicateAndMutator());
    }
}

final class AndRemovalRow3Fixture {

    private AndRemovalRow3Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 0;
        return a.and(b).test(5);
    }
}

final class OrRemovalRow4Fixture {

    private OrRemovalRow4Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 10;
        return a.or(b).test(-5);
    }
}

final class AndSideEffectRow5Fixture {

    private AndSideEffectRow5Fixture() {
    }

    static List<String> run() {
        final List<String> log = new ArrayList<>();
        final Predicate<Integer> a = make(log, "a");
        final Predicate<Integer> b = probe(log);
        final boolean result = a.and(b).test(5);
        log.add(Boolean.toString(result));
        return log;
    }

    private static Predicate<Integer> make(final List<String> log, final String tag) {
        log.add("make:" + tag);
        return i -> true;
    }

    private static Predicate<Integer> probe(final List<String> log) {
        log.add("probe");
        return i -> false;
    }
}

final class ChainRemovalRow9Fixture {

    private ChainRemovalRow9Fixture() {
    }

    static List<Boolean> run() {
        final Predicate<Integer> a = i -> i > 0;
        final Predicate<Integer> b = i -> i < 0;
        final Predicate<Integer> c = i -> i % 2 == 0;
        final Predicate<Integer> chained = a.and(b).or(c);
        return List.of(chained.test(5), chained.test(4));
    }
}

final class BiPredicateRow10Fixture {

    private BiPredicateRow10Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> p = i -> i > 0;
        final BiPredicate<Integer, Integer> bp = (x, y) -> x > y;
        final boolean fromPredicate = p.and(i -> i < 100).test(5);
        final boolean fromBiPredicate = bp.and((x, y) -> x < y).test(5, 3);
        return fromPredicate && fromBiPredicate;
    }
}

final class InterfaceReceiverRow11Fixture {

    private InterfaceReceiverRow11Fixture() {
    }

    static boolean run() {
        final Predicate<Integer> p = i -> i > 0;
        return p.and(i -> i < 100).test(5);
    }
}

final class IsEqualRow12Fixture {

    private IsEqualRow12Fixture() {
    }

    static boolean run() {
        final boolean equal = Predicate.isEqual("foo").test("foo");
        final Predicate<String> p = s -> s.length() > 2;
        final boolean combined = p.and(s -> s.startsWith("f")).test("foo");
        return equal && combined;
    }
}

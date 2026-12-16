/* SPDX-License-Identifier: Apache-2.0 */
package bradley.pit.reactive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static bradley.pit.reactive.ReactiveSwapHarness.callsIn;
import static bradley.pit.reactive.ReactiveSwapHarness.containsIconst1;
import static bradley.pit.reactive.ReactiveSwapHarness.hasAnyCall;
import static bradley.pit.reactive.ReactiveSwapHarness.hasCall;
import static bradley.pit.reactive.ReactiveSwapHarness.invokeStatic;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantBytes;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantClass;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantsOf;
import static bradley.pit.reactive.ReactiveSwapHarness.only;
import static bradley.pit.reactive.ReactiveSwapHarness.setStaticInt;
import static bradley.pit.reactive.ReactiveSwapHarness.staticInt;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.reloc.asm.Opcodes;
import akka.NotUsed;
import akka.stream.javadsl.Flow;
import akka.stream.javadsl.Source;
import reactor.core.publisher.Flux;
import bradley.pit.reactive.akka.SwapMapAkkaMutator;
import bradley.pit.reactive.mutiny.SwapMapMutinyMutator;

/**
 * Blind acceptance tests for SWAP_MAP_AKKA, derived from docs/history/contracts/P2.12.md only. The swap is
 * arity-changing (flatMapConcat ⇄ flatMapMerge), so the direction is read from the emitted
 * bytecode: the invoked name, the presence/absence of the leading int in the descriptor, and the
 * inserted {@code iconst_1}.
 */
class SwapMapAkkaMutatorTest {

    private static final SwapMapAkkaMutator AKKA = new SwapMapAkkaMutator();
    private static final SwapMapMutinyMutator MUTINY = new SwapMapMutinyMutator();
    private static final String SOURCE = "akka/stream/javadsl/Source";
    private static final String FLOW = "akka/stream/javadsl/Flow";
    private static final String FUNC_SRC_DESC = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String INT_FUNC_SRC_DESC = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String FUNC_FLOW_DESC = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";
    private static final String INT_FUNC_FLOW_DESC = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";

    @Test
    void aSourceFlatMapConcatYieldsOneMutantWithParallelismOne() {
        // spec: P2.12#O3, P2.12#I1, P2.12#I3 — flatMapConcat yields exactly one flatMapMerge mutant
        // whose leading int is the constant 1 and whose Function argument is unchanged.
        final MutationDetails details = only(mutantsOf(SourceFlatMapConcatFixture.class, AKKA));
        final byte[] bytes = mutantBytes(details, AKKA);
        final ReactiveSwapHarness.Call call = callsIn(bytes).stream()
                .filter(c -> c.getOwner().equals(SOURCE) && c.getName().equals("flatMapMerge")).findFirst()
                .orElseThrow(() -> new AssertionError("no flatMapMerge rename found"));
        assertEquals("flatMapMerge", call.getName());
        assertEquals(INT_FUNC_SRC_DESC, call.getDescriptor(), "descriptor gains the leading int (O3)");
        assertEquals(Opcodes.INVOKEVIRTUAL, call.getOpcode(), "Source flatMap is an invokevirtual");
        assertTrue(containsIconst1(bytes),
                "the inserted parallelism must be the int constant 1 (O3)");
    }

    @Test
    void aSourceFlatMapMergeYieldsOneMutantWithoutTheInt() {
        // spec: P2.12#O4, P2.12#I1, P2.12#I3 — flatMapMerge yields exactly one flatMapConcat mutant
        // whose int argument is dropped and whose Function argument is unchanged.
        final MutationDetails details = only(mutantsOf(SourceFlatMapMergeFixture.class, AKKA));
        final byte[] bytes = mutantBytes(details, AKKA);
        final ReactiveSwapHarness.Call call = callsIn(bytes).stream()
                .filter(c -> c.getOwner().equals(SOURCE) && c.getName().equals("flatMapConcat")).findFirst()
                .orElseThrow(() -> new AssertionError("no flatMapConcat rename found"));
        assertEquals("flatMapConcat", call.getName());
        assertEquals(FUNC_SRC_DESC, call.getDescriptor(), "descriptor loses the leading int (O4)");
        assertFalse(hasCall(bytes, SOURCE, "flatMapMerge"), "the flatMapMerge name must be gone (I2)");
    }

    @Test
    void flowCombinatorsMutateTheSameWayAsSource() {
        // spec: P2.12#O5, P2.12#I2 — the same two calls on Flow mutate identically to Source.
        final MutationDetails concat = only(mutantsOf(FlowFlatMapConcatFixture.class, AKKA));
        final byte[] concatBytes = mutantBytes(concat, AKKA);
        assertTrue(hasCall(concatBytes, FLOW, "flatMapMerge"), "Flow.flatMapConcat → flatMapMerge (O5)");
        assertTrue(callsIn(concatBytes).stream().anyMatch(
                c -> c.getOwner().equals(FLOW) && c.getName().equals("flatMapMerge")
                        && c.getDescriptor().equals(INT_FUNC_FLOW_DESC)),
                "Flow mutant gains the leading int descriptor (O5)");

        final MutationDetails merge = only(mutantsOf(FlowFlatMapMergeFixture.class, AKKA));
        final byte[] mergeBytes = mutantBytes(merge, AKKA);
        assertTrue(hasCall(mergeBytes, FLOW, "flatMapConcat"), "Flow.flatMapMerge → flatMapConcat (O5)");
        assertTrue(callsIn(mergeBytes).stream().anyMatch(
                c -> c.getOwner().equals(FLOW) && c.getName().equals("flatMapConcat")
                        && c.getDescriptor().equals(FUNC_FLOW_DESC)),
                "Flow mutant loses the leading int descriptor (O5)");
    }

    @Test
    void aFlatMapConcatOnANonAkkaOwnerYieldsNoMutant() {
        // spec: P2.12#O8, P2.12#I4 — a same-named method on a non-Akka owner is left silently
        // untouched.
        assertEquals(0, mutantsOf(NonAkkaFlatMapConcatFixture.class, AKKA).size(),
                "a flatMapConcat on a non-Akka owner must yield no mutant (O8)");
    }

    @Test
    void droppingTheIntArgumentDoesNotEvaluateTheParallelismExpression() throws Exception {
        // spec: P2.12#O11 — the flatMapMerge→flatMapConcat mutant drops the int argument, so a
        // side-effecting parallelism expression is not evaluated in the mutant.
        final MutationDetails details = only(mutantsOf(SideEffectParallelismFixture.class, AKKA));
        final byte[] bytes = mutantBytes(details, AKKA);
        assertTrue(hasCall(bytes, SOURCE, "flatMapConcat"), "the mutant must drop the int (O11)");
        final Class<?> loaded = ReactiveSwapHarness.define(SideEffectParallelismFixture.class.getName(),
                bytes);
        setStaticInt(loaded, "parallelismCalls", 0);
        invokeStatic(loaded, "run");
        assertEquals(0, staticInt(loaded, "parallelismCalls"),
                "the dropped parallelism expression must not run in the flatMapConcat mutant (O11)");
    }

    @Test
    void akkaAndSwapMapEachMatchOnlyTheirOwnCall() {
        // spec: P2.12#O7, P2.12#I5 — each operator run alone on a fixture holding both a
        // Source.flatMapConcat and a Reactor Flux.concatMap mutates only its own framework's call.
        // Run alone, not co-selected (see the I5 co-selection note).
        final List<MutationDetails> akkaFound = mutantsOf(AkkaAndFluxFixture.class, AKKA);
        assertEquals(1, akkaFound.size(), "the Akka operator yields exactly one mutant (O7)");
        assertEquals(SwapMapAkkaMutator.ID, akkaFound.get(0).getMutator());
        final byte[] akkaBytes = mutantBytes(akkaFound.get(0), AKKA);
        assertTrue(hasCall(akkaBytes, SOURCE, "flatMapMerge"),
                "the Akka mutant swaps the Source.flatMapConcat call (O7)");
        assertFalse(hasAnyCall(akkaBytes, "reactor/core/publisher/Flux", "flatMap", "switchMap"),
                "the Akka mutant must not touch the Flux call (I5)");

        final List<MutationDetails> fluxFound = mutantsOf(AkkaAndFluxFixture.class,
                new SwapMapMutator());
        assertEquals(2, fluxFound.size(), "Flux.concatMap yields two SWAP_MAP mutants (O7)");
        for (final MutationDetails d : fluxFound) {
            final byte[] bytes = mutantBytes(d, new SwapMapMutator());
            assertTrue(hasAnyCall(bytes, "reactor/core/publisher/Flux", "flatMap", "switchMap"),
                    "the Flux call must carry the P2.10 SWAP_MAP mutant (O7)");
            assertFalse(hasCall(bytes, SOURCE, "flatMapMerge"),
                    "the Flux mutant must not touch the Akka call (I5)");
        }
    }

    @Test
    void anAkkaCallIsNotMatchedByTheMutinyOrReactorOperators() {
        // spec: P2.12#I5 — a pure Akka fixture yields no Mutiny or P2.10 SWAP_MAP mutant.
        assertEquals(0, mutantsOf(SourceFlatMapConcatFixture.class, MUTINY).size(),
                "the Mutiny operator must not match a Source.flatMapConcat call (I5)");
        assertEquals(0, mutantsOf(SourceFlatMapConcatFixture.class, new SwapMapMutator()).size(),
                "the P2.10 SWAP_MAP operator must not match a Source.flatMapConcat call (I5)");
    }

    @Test
    void aBranchingParallelismIsLeftUnmutatedRatherThanGuessedAt() {
        // spec: P2.12#O12 — a flatMapMerge whose int parallelism spans a jump target (a ternary)
        // cannot be dropped cleanly, so the site is refused with no mutant rather than emitting
        // bytecode that fails verification.
        assertEquals(0, mutantsOf(TernaryParallelismFixture.class, AKKA).size(),
                "a branching parallelism must yield no mutant, not broken bytecode (O12)");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.12#O10, P2.12#I1 — the Akka mutants change arity, so the verifier is the decisive
        // check that the int is inserted/dropped without a stack under/overflow.
        for (final Class<?> fixture : List.of(SourceFlatMapConcatFixture.class,
                SourceFlatMapMergeFixture.class, FlowFlatMapConcatFixture.class,
                FlowFlatMapMergeFixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture, AKKA);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Class<?> loaded = mutantClass(fixture, details, AKKA);
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }
}

final class SourceFlatMapConcatFixture {

    private SourceFlatMapConcatFixture() {
    }

    static Source<Integer, NotUsed> run() {
        return Source.single(42).flatMapConcat(x -> Source.single(x));
    }
}

final class SourceFlatMapMergeFixture {

    private SourceFlatMapMergeFixture() {
    }

    static Source<Integer, NotUsed> run() {
        return Source.single(42).flatMapMerge(7, x -> Source.single(x));
    }
}

final class FlowFlatMapConcatFixture {

    private FlowFlatMapConcatFixture() {
    }

    static Flow<Integer, Integer, NotUsed> run() {
        return Flow.of(Integer.class).flatMapConcat(x -> Source.single(x));
    }
}

final class FlowFlatMapMergeFixture {

    private FlowFlatMapMergeFixture() {
    }

    static Flow<Integer, Integer, NotUsed> run() {
        return Flow.of(Integer.class).flatMapMerge(7, x -> Source.single(x));
    }
}

final class NonAkkaFlatMapConcatFixture {

    private NonAkkaFlatMapConcatFixture() {
    }

    static Object run() {
        return new NonAkkaConcat().flatMapConcat(x -> new NonAkkaConcat());
    }
}

final class NonAkkaConcat {

    NonAkkaConcat flatMapConcat(akka.japi.function.Function<Object, NonAkkaConcat> fn) {
        return this;
    }
}

final class SideEffectParallelismFixture {

    static int parallelismCalls;

    private SideEffectParallelismFixture() {
    }

    static int parallelism() {
        parallelismCalls++;
        return 7;
    }

    static Source<Integer, NotUsed> run() {
        return Source.single(42).flatMapMerge(parallelism(), x -> Source.single(x));
    }
}

final class AkkaAndFluxFixture {

    private AkkaAndFluxFixture() {
    }

    static Object run() {
        return List.of(
                Flux.just(1).concatMap(x -> Flux.just(x)),
                Source.single(1).flatMapConcat(x -> Source.single(x)));
    }
}

final class TernaryParallelismFixture {

    private TernaryParallelismFixture() {
    }

    static Source<Integer, NotUsed> run(boolean cond) {
        return Source.single(42).flatMapMerge(cond ? 5 : 7, x -> Source.single(x));
    }
}

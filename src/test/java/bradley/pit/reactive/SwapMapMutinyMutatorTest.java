/* SPDX-License-Identifier: Apache-2.0 */
package bradley.pit.reactive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static bradley.pit.reactive.ReactiveSwapHarness.callsIn;
import static bradley.pit.reactive.ReactiveSwapHarness.hasAnyCall;
import static bradley.pit.reactive.ReactiveSwapHarness.hasCall;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantBytes;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantClass;
import static bradley.pit.reactive.ReactiveSwapHarness.mutantsOf;
import static bradley.pit.reactive.ReactiveSwapHarness.only;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.reloc.asm.Opcodes;
import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import bradley.pit.reactive.akka.SwapMapAkkaMutator;
import bradley.pit.reactive.mutiny.SwapMapMutinyMutator;

/**
 * Blind acceptance tests for SWAP_MAP_MUTINY, derived from docs/history/contracts/P2.12.md only. The
 * direction of each mutant is read from the emitted bytecode (the invoked combinator name, owner
 * and descriptor), never from runtime behaviour, which the two combinators do not distinguish on a
 * synchronous source.
 */
class SwapMapMutinyMutatorTest {

    private static final SwapMapMutinyMutator MUTINY = new SwapMapMutinyMutator();
    private static final SwapMapAkkaMutator AKKA = new SwapMapAkkaMutator();
    private static final String MULTI = "io/smallrye/mutiny/Multi";
    private static final String FUNC_DESC = "(Ljava/util/function/Function;)Lio/smallrye/mutiny/Multi;";

    @Test
    void aMultiFlatMapCallYieldsOneMutantRenamedToConcatMap() {
        // spec: P2.12#O1, P2.12#I2 — flatMap yields exactly one mutant renamed to concatMap; owner
        // and descriptor unchanged, and it stays an invokeinterface.
        final MutationDetails details = only(mutantsOf(MultiFlatMapFixture.class, MUTINY));
        final byte[] bytes = mutantBytes(details, MUTINY);
        final ReactiveSwapHarness.Call call = callsIn(bytes).stream()
                .filter(c -> c.getOwner().equals(MULTI) && c.getName().equals("concatMap")).findFirst()
                .orElseThrow(() -> new AssertionError("no concatMap rename found: " + callsIn(bytes)));
        assertEquals(MULTI, call.getOwner());
        assertEquals("concatMap", call.getName());
        assertEquals(FUNC_DESC, call.getDescriptor(), "owner and descriptor must be unchanged (O1/I1)");
        assertEquals(Opcodes.INVOKEINTERFACE, call.getOpcode(), "Multi flatMap is an invokeinterface");
    }

    @Test
    void aMultiConcatMapCallYieldsOneMutantRenamedToFlatMap() {
        // spec: P2.12#O2, P2.12#I2 — concatMap yields exactly one mutant renamed to flatMap, never
        // concatMap itself.
        final MutationDetails details = only(mutantsOf(MultiConcatMapFixture.class, MUTINY));
        final byte[] bytes = mutantBytes(details, MUTINY);
        assertTrue(hasCall(bytes, MULTI, "flatMap"), "concatMap must be renamed to flatMap (O2)");
        assertFalse(hasCall(bytes, MULTI, "concatMap"), "the original concatMap name must be gone (I2)");
    }

    @Test
    void aHandRolledFlatMapOrConcatMapYieldsNoMutant() {
        // spec: P2.12#O8, P2.12#I4 — a flatMap/concatMap on a non-Multi owner is left silently
        // untouched, regardless of the method name.
        assertEquals(0, mutantsOf(HandRolledMultiFixture.class, MUTINY).size(),
                "a hand-rolled flatMap/concatMap owner must yield no mutant (O8)");
    }

    @Test
    void aUniFlatMapCallYieldsNoMutant() {
        // spec: P2.12#O9, P2.12#I4 — Uni has no concatMap alternative, so Uni.flatMap must yield
        // no mutant (there is nothing to swap to).
        assertEquals(0, mutantsOf(UniFlatMapFixture.class, MUTINY).size(),
                "a Uni.flatMap call must yield no mutant (O9)");
    }

    @Test
    void twoMultiSitesStreamIndependently() {
        // spec: P2.12#I6 — the rename streams like P2.10: two combinator sites each yield their one
        // mutant in a single pass, no buffering collapse.
        assertEquals(2, mutantsOf(MultiTwoSiteFixture.class, MUTINY).size(),
                "two Multi combinator sites must yield one mutant each (I6)");
    }

    @Test
    void mutinyAndAkkaEachMatchOnlyTheirOwnCall() {
        // spec: P2.12#O6, P2.12#I5 — each operator run alone on a fixture holding both a
        // Multi.flatMap and a Source.flatMapConcat mutates only its own framework's call. Run
        // alone, not co-selected: the buffering Akka operator cannot sit outer to a streaming
        // operator (see the I5 co-selection note), so isolation is proven per-operator.
        final List<MutationDetails> mutinyFound = mutantsOf(MutinyAndAkkaFixture.class, MUTINY);
        assertEquals(1, mutinyFound.size(), "the Mutiny operator yields exactly one mutant (O6)");
        assertEquals(SwapMapMutinyMutator.ID, mutinyFound.get(0).getMutator());
        final byte[] mutinyBytes = mutantBytes(mutinyFound.get(0), MUTINY);
        assertTrue(hasCall(mutinyBytes, MULTI, "concatMap"),
                "the Mutiny mutant renames the Multi.flatMap call (O6)");
        assertFalse(hasCall(mutinyBytes, "akka/stream/javadsl/Source", "flatMapMerge"),
                "the Mutiny mutant must not touch the Akka call (I5)");

        final List<MutationDetails> akkaFound = mutantsOf(MutinyAndAkkaFixture.class, AKKA);
        assertEquals(1, akkaFound.size(), "the Akka operator yields exactly one mutant (O6)");
        assertEquals(SwapMapAkkaMutator.ID, akkaFound.get(0).getMutator());
        final byte[] akkaBytes = mutantBytes(akkaFound.get(0), AKKA);
        assertTrue(hasCall(akkaBytes, "akka/stream/javadsl/Source", "flatMapMerge"),
                "the Akka mutant swaps the Source.flatMapConcat call (O6)");
        assertFalse(hasCall(akkaBytes, MULTI, "concatMap"),
                "the Akka mutant must not touch the Mutiny call (I5)");
    }

    @Test
    void aMutinyCallIsNotMatchedByTheAkkaOrReactorOperators() {
        // spec: P2.12#I5 — a pure Mutiny fixture yields no Akka or P2.10 SWAP_MAP mutant.
        assertEquals(0, mutantsOf(MultiFlatMapFixture.class, AKKA).size(),
                "the Akka operator must not match a Mutiny Multi.flatMap call (I5)");
        assertEquals(0, mutantsOf(MultiFlatMapFixture.class, new SwapMapMutator()).size(),
                "the P2.10 SWAP_MAP operator must not match a Mutiny Multi.flatMap call (I5)");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.12#O10, P2.12#I1 — a Mutiny mutant keeps owner and descriptor, so every emitted
        // class loads and links without a VerifyError.
        for (final Class<?> fixture : List.of(MultiFlatMapFixture.class, MultiConcatMapFixture.class,
                MultiTwoSiteFixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture, MUTINY);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Class<?> loaded = mutantClass(fixture, details, MUTINY);
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }
}

final class MultiFlatMapFixture {

    private MultiFlatMapFixture() {
    }

    static Multi<Integer> run() {
        return Multi.createFrom().item(1).flatMap(x -> Multi.createFrom().item(x));
    }
}

final class MultiConcatMapFixture {

    private MultiConcatMapFixture() {
    }

    static Multi<Integer> run() {
        return Multi.createFrom().item(1).concatMap(x -> Multi.createFrom().item(x));
    }
}

final class MultiTwoSiteFixture {

    private MultiTwoSiteFixture() {
    }

    static Multi<Integer> run() {
        return Multi.createFrom().item(1).flatMap(x -> Multi.createFrom().item(x))
                .concatMap(x -> Multi.createFrom().item(x));
    }
}

final class HandRolledMultiFixture {

    private HandRolledMultiFixture() {
    }

    static Object run() {
        return new HandRolledMulti().flatMap(x -> new HandRolledMulti());
    }
}

final class HandRolledMulti {

    HandRolledMulti flatMap(java.util.function.Function<Object, HandRolledMulti> fn) {
        return this;
    }

    HandRolledMulti concatMap(java.util.function.Function<Object, HandRolledMulti> fn) {
        return this;
    }
}

final class UniFlatMapFixture {

    private UniFlatMapFixture() {
    }

    static Uni<Integer> run() {
        return Uni.createFrom().item(1).flatMap(x -> Uni.createFrom().item(x));
    }
}

final class MutinyAndAkkaFixture {

    private MutinyAndAkkaFixture() {
    }

    static Object run() {
        return List.of(
                Multi.createFrom().item(1).flatMap(x -> Multi.createFrom().item(x)),
                akka.stream.javadsl.Source.single(1)
                        .flatMapConcat(x -> akka.stream.javadsl.Source.single(x)));
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ServiceLoader;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import bradley.pit.chain.RemoveChainedCallMutator;
import bradley.pit.chain.StrictRemoveChainedCallMutator;
import bradley.pit.screening.ScreeningBooleanMutator;
import bradley.pit.screening.ScreeningEmptyMutator;
import bradley.pit.screening.ScreeningNullMutator;
import bradley.pit.screening.ScreeningVoidMutator;
import bradley.pit.screening.ScreeningZeroMutator;
import bradley.pit.env.CharsetAsciiMutator;
import bradley.pit.env.CharsetIso88591Mutator;
import bradley.pit.env.ClockEpochMutator;
import bradley.pit.env.EnvMissingMutator;
import bradley.pit.env.LocaleTurkishMutator;
import bradley.pit.predicate.RemovePredicateAndMutator;
import bradley.pit.predicate.RemovePredicateNegationMutator;
import bradley.pit.predicate.RemovePredicateOrMutator;
import bradley.pit.predicate.SwapPredicateAndMutator;
import bradley.pit.predicate.SwapPredicateOrMutator;
import bradley.pit.stream.RemoveStreamDistinctMutator;
import bradley.pit.stream.RemoveStreamFilterMutator;
import bradley.pit.stream.RemoveStreamLimitMutator;
import bradley.pit.stream.RemoveStreamSkipMutator;
import bradley.pit.stream.RemoveStreamSortedMutator;
import bradley.pit.stream.StrictRemoveStreamFilterMutator;
import bradley.pit.stream.StrictRemoveStreamLimitMutator;
import bradley.pit.stream.StrictRemoveStreamSkipMutator;
import bradley.pit.stream.StrictRemoveStreamSortedMutator;
import bradley.pit.swap.SwapAllMatchMutator;
import bradley.pit.swap.SwapParamsMutator;
import bradley.pit.vararg.AddLastVarargMutator;
import bradley.pit.vararg.RemoveLastVarargMutator;
import bradley.pit.reactive.SwapMapMutator;
import bradley.pit.reactive.akka.SwapMapAkkaMutator;
import bradley.pit.reactive.mutiny.SwapMapMutinyMutator;
import bradley.pit.field.FieldWritesMutator;
import bradley.pit.field.FieldWritesStrictMutator;

/** The Surface section of the contract, and nothing else: how PIT finds the mutator, and its name. */
class MutatorSurfaceTest {

    @Test
    void pitDiscoversTheMutatorThroughTheServiceLoader() {
        // spec: PIT's Mutator static initialiser loads MethodMutatorFactory via ServiceLoader
        // (pitest 1.30.2, Mutator.java:55), so discovery is a service file, not a registration call.
        boolean found = StreamSupport
                .stream(ServiceLoader.load(MethodMutatorFactory.class).spliterator(), false)
                .anyMatch(m -> RemoveStreamFilterMutator.ID.equals(m.getName()));
        assertTrue(found, "the services file must name the mutator, or a user cannot select it");
    }

    @Test
    void advertisesTheIdTheContractPromises() {
        // spec: docs/history/contracts/P1.5.md, Surface — the id is the string a user writes in mutators=
        assertEquals("bradley.REMOVE_STREAM_FILTER", new RemoveStreamFilterMutator().getName());
    }

    @Test
    void everyRemovalOperatorIsSelectableById() throws Exception {
        // spec: docs/history/contracts/P2.1.md (Surface) and P1.5's "two ids, not one id and a flag" — a
        // baseline must record which removal semantics produced a mutant. Read from our own service
        // file rather than iterating ServiceLoader, which instantiates every PIT provider on the
        // classpath and one of PIT's own cannot be constructed that way.
        final String[] listed = java.nio.charset.StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(
                getClass().getResourceAsStream("/META-INF/services/"
                        + MethodMutatorFactory.class.getName()).readAllBytes()))
                .toString().trim().split("\\s+", -1);
        final String[] ids = {
                RemoveStreamFilterMutator.ID, StrictRemoveStreamFilterMutator.ID,
                RemoveStreamSortedMutator.ID, StrictRemoveStreamSortedMutator.ID,
                RemoveStreamDistinctMutator.ID,
                RemoveStreamLimitMutator.ID, StrictRemoveStreamLimitMutator.ID,
                RemoveStreamSkipMutator.ID, StrictRemoveStreamSkipMutator.ID,
                SwapParamsMutator.ID, SwapAllMatchMutator.ID,
                RemoveChainedCallMutator.ID, StrictRemoveChainedCallMutator.ID,
                ScreeningVoidMutator.ID, ScreeningBooleanMutator.ID, ScreeningZeroMutator.ID,
                ScreeningEmptyMutator.ID, ScreeningNullMutator.ID,
                ClockEpochMutator.ID, LocaleTurkishMutator.ID, CharsetAsciiMutator.ID,
                CharsetIso88591Mutator.ID, EnvMissingMutator.ID,
                RemovePredicateNegationMutator.ID, RemovePredicateAndMutator.ID,
                RemovePredicateOrMutator.ID, SwapPredicateOrMutator.ID, SwapPredicateAndMutator.ID,
                RemoveLastVarargMutator.ID, AddLastVarargMutator.ID,
                SwapMapMutator.ID, SwapMapAkkaMutator.ID, SwapMapMutinyMutator.ID,
                FieldWritesMutator.ID, FieldWritesStrictMutator.ID,
        };
        assertEquals(ids.length, listed.length, "the services file must list every removal id");
        for (int i = 0; i < listed.length; i++) {
            assertEquals(ids[i], Class.forName(listed[i]).getMethod("getName")
                    .invoke(Class.forName(listed[i]).getDeclaredConstructor().newInstance()));
        }
    }

}

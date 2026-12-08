/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Mutant;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;

/**
 * Regression for the "one buffering mutator per run" collision: every mutant found by the full
 * operator set must regenerate individually in {@code getMutation}, where PIT runs a single mutator.
 * A mutator that buffers the whole method and replays it through the next mutator inflates the
 * instruction index, so the index recorded alongside every other mutator no longer matches the index
 * recorded alone, and {@code getMutation} returns an empty mutant. Spec: P5.4 (dogfood) and P2.2.
 *
 * <p>The dogfood set has a single buffering mutator (FIELD_WRITES_STRICT) whose site coincides with
 * the streaming FIELD_WRITES site, so the inline flush keeps the index aligned. Two buffering
 * mutators with different sites still drift — see the "one buffering mutator per run" notes.
 */
class MultiMutatorReproTest {

    private static final String FIXTURE = "bradley.pit.screening.MultiMutatorReproTest$Fixture";

    @Test
    void everyMutantRegeneratesIndividuallyAcrossTheFullSet() throws Exception {
        // spec: P2.10#I5 — a mutator that buffers and replays the method inflates the downstream
        // instruction index, so the index recorded alongside other mutators no longer matches the one
        // recorded alone and getMutation returns an empty mutant.
        final Mutater mutater = new GregorMutationEngine(config()).createMutator(name -> {
            if (!name.replace('/', '.').equals(FIXTURE)) {
                return java.util.Optional.empty();
            }
            try (java.io.InputStream in = getClass().getResourceAsStream(
                    "/bradley/pit/screening/MultiMutatorReproTest$Fixture.class")) {
                return java.util.Optional.of(in.readAllBytes());
            } catch (final java.io.IOException e) {
                throw new RuntimeException(e);
            }
        });

        final List<MutationDetails> found = mutater.findMutations(ClassName.fromString(FIXTURE));
        assertFalse(found.isEmpty(), "the fixture must yield mutants");

        for (final MutationDetails details : found) {
            try {
                final Mutant mutant = mutater.getMutation(details.getId());
                assertNotNull(mutant, "getMutation returned no mutant for " + details.getId());
                assertTrue(mutant.getBytes().length > 0,
                        "empty mutant for " + details.getId());
            } catch (final RuntimeException e) {
                throw new AssertionError("getMutation failed for " + details.getId()
                        + " (mutator=" + details.getMutator() + ")", e);
            }
        }
    }

    private static MutationEngineConfiguration config() {
        return new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                final String[] names = {
                    "bradley.pit.field.FieldWritesMutator",
                    "bradley.pit.field.FieldWritesStrictMutator",
                    "bradley.pit.swap.SwapParamsMutator",
                    "bradley.pit.swap.SwapAllMatchMutator",
                    "bradley.pit.chain.RemoveChainedCallMutator",
                    "bradley.pit.chain.StrictRemoveChainedCallMutator",
                    "bradley.pit.predicate.RemovePredicateAndMutator",
                    "bradley.pit.predicate.RemovePredicateOrMutator",
                    "bradley.pit.predicate.RemovePredicateNegationMutator",
                    "bradley.pit.predicate.SwapPredicateAndMutator",
                    "bradley.pit.predicate.SwapPredicateOrMutator",
                    "bradley.pit.stream.RemoveStreamFilterMutator",
                    "bradley.pit.stream.RemoveStreamDistinctMutator",
                    "bradley.pit.stream.RemoveStreamLimitMutator",
                    "bradley.pit.stream.RemoveStreamSortedMutator",
                    "bradley.pit.stream.RemoveStreamSkipMutator",
                    "bradley.pit.vararg.RemoveLastVarargMutator",
                    "bradley.pit.vararg.AddLastVarargMutator",
                    "bradley.pit.reactive.akka.SwapMapAkkaMutator",
                    "bradley.pit.screening.ScreeningNullMutator",
                    "bradley.pit.screening.ScreeningZeroMutator",
                    "bradley.pit.screening.ScreeningEmptyMutator",
                };
                final java.util.List<MethodMutatorFactory> all = new java.util.ArrayList<>();
                for (final String name : names) {
                    try {
                        all.add(Class.forName(name).asSubclass(MethodMutatorFactory.class)
                                .getDeclaredConstructor().newInstance());
                    } catch (final Exception e) {
                        throw new RuntimeException(e);
                    }
                }
                return all;
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
    }

    static final class Fixture {
        private int value = 42;

        int zero() {
            return value;
        }

        int write() {
            value = 99;
            return value;
        }

        int swap(final int a, final int b) {
            return a - b;
        }

        @SuppressWarnings("UnnecessaryStringBuilder")
        String chained() {
            return new StringBuilder("a").append("b").toString();
        }

        int varargs() {
            return count(1, 2, 3);
        }

        static int count(final int... xs) {
            return xs.length;
        }

        Object akka() {
            return akka.stream.javadsl.Source.single(1)
                    .flatMapConcat(x -> akka.stream.javadsl.Source.single(x));
        }
    }
}

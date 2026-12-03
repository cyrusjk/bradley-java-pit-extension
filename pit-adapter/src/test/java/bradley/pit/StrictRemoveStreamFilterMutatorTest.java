/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Mutant;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;

/**
 * The difference between the two removal operators, and nothing else.
 *
 * <p>{@link RemoveStreamFilterMutator} substitutes a pass-through call, so the expression that builds
 * the predicate still runs. {@link StrictRemoveStreamFilterMutator} deletes that expression as well.
 * Both are "the filter stage never runs"; they differ in what else does not run.
 */
class StrictRemoveStreamFilterMutatorTest {

    @Test
    void aSiteWhoseArgumentSpansAJumpTargetIsRefusedAndNamed() {
        // oracle: docs/contracts/P1.5.md Amendment 2 — the strict operator may refuse, and must say so.
        // The swap operator is the precondition: the site is matched, it is the deletion that cannot be
        // expressed, so a zero here cannot mean "no filter call was found".
        assertEquals(1, mutants(RemoveStreamFilterMutator.ID, SpanFixture.class).size(),
                "precondition: the site is matched by the swap operator");

        final java.util.List<String> logged = new java.util.ArrayList<>();
        final java.util.logging.Logger log = java.util.logging.Logger.getLogger("bradley.pit");
        final java.util.logging.Handler handler = new java.util.logging.Handler() {
            @Override
            public void publish(final java.util.logging.LogRecord record) {
                logged.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        log.addHandler(handler);
        final List<MutationDetails> found;
        try {
            found = mutants(StrictRemoveStreamFilterMutator.ID, SpanFixture.class);
        } finally {
            log.removeHandler(handler);
        }

        assertEquals(0, found.size(),
                "a site whose argument spans a jump target must not be mutated, got: " + found);
        assertEquals(1, logged.size(), "exactly one diagnostic, got: " + logged);
        assertEquals(true, logged.get(0).contains("jump target"),
                "the diagnostic must name the reason, got: " + logged);
        assertEquals(true, logged.get(0).contains("SpanFixture.count"),
                "the diagnostic must name the site, got: " + logged);
    }

    @Test
    void swapKeepsTheArgumentExpressionSoTheFactoryStillRuns() throws Exception {
        // oracle: docs/contracts/P1.5.md Amendment 2 — the swap mutant is frame-neutral and therefore
        // leaves the argument's evaluation in place; CALLS proves the difference is real, not assumed.
        BuildCounter.builds = 0;
        assertEquals(2L, (Long) call(mutantClass(RemoveStreamFilterMutator.ID), "count"));
        assertEquals(1, BuildCounter.builds,
                "a call swap still evaluates the argument expression");
    }

    @Test
    void strictDeletesTheArgumentExpressionSoTheFactoryDoesNotRun() throws Exception {
        // oracle: docs/contracts/P1.5.md Amendment 2 — strict removal deletes the argument's producing
        // instructions, so a side-effecting factory is not evaluated either.
        BuildCounter.builds = 0;
        assertEquals(2L, (Long) call(mutantClass(StrictRemoveStreamFilterMutator.ID), "count"));
        assertEquals(0, BuildCounter.builds,
                "strict removal deletes the argument expression, so nothing builds a predicate");
    }

    @Test
    void theTwoOperatorsAreDistinctMutantsOfTheSameSite() throws Exception {
        // oracle: docs/contracts/P1.5.md Surface — two ids, so a baseline always records which
        // semantics produced a mutant and two runs cannot be compared across them by accident.
        List<MutationDetails> swap = mutants(RemoveStreamFilterMutator.ID);
        List<MutationDetails> strict = mutants(StrictRemoveStreamFilterMutator.ID);
        assertEquals(1, swap.size());
        assertEquals(1, strict.size());
        assertEquals(swap.get(0).getLineNumber(), strict.get(0).getLineNumber());
        assertNotEquals(swap.get(0).getId().getMutator(), strict.get(0).getId().getMutator());
    }

    // ---------------------------------------------------------------- harness

    private static MutationEngineConfiguration configuration(final String id) {
        final MethodMutatorFactory factory;
        if (RemoveStreamFilterMutator.ID.equals(id)) {
            factory = new RemoveStreamFilterMutator();
        } else if (StrictRemoveStreamFilterMutator.ID.equals(id)) {
            factory = new StrictRemoveStreamFilterMutator();
        } else {
            throw new IllegalArgumentException(id);
        }
        return new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(factory);
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
    }

    private static List<MutationDetails> mutants(final String id) {
        return mutants(id, StrictFixture.class);
    }

    private static List<MutationDetails> mutants(final String id, final Class<?> fixture) {
        return new GregorMutationEngine(configuration(id))
                .createMutator(StrictRemoveStreamFilterMutatorTest::bytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static Object mutantClass(final String id) throws Exception {
        final MutationDetails details = mutants(id).get(0);
        final Mutant mutant = new GregorMutationEngine(configuration(id))
                .createMutator(StrictRemoveStreamFilterMutatorTest::bytes)
                .getMutation(details.getId());
        final byte[] definition = mutant.getBytes();
        final ClassLoader loader = new ClassLoader(StrictRemoveStreamFilterMutatorTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String name, final boolean resolve)
                    throws ClassNotFoundException {
                if (!StrictFixture.class.getName().equals(name)) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    final Class<?> loaded = findLoadedClass(name);
                    return null == loaded ? defineClass(name, definition, 0, definition.length) : loaded;
                }
            }
        };
        return loader.loadClass(StrictFixture.class.getName());
    }

    private static Object call(final Object type, final String method) throws Exception {
        return ((Class<?>) type).getMethod(method).invoke(null);
    }

    private static Optional<byte[]> bytes(final String name) {
        try (java.io.InputStream in = StrictRemoveStreamFilterMutatorTest.class
                .getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            return null == in ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (java.io.IOException e) {
            return Optional.empty();
        }
    }

}

/** Argument built on two paths that merge before the call: the strict operator must refuse this site. */
final class SpanFixture {

    static long count(final boolean shortOnly) {
        return java.util.stream.Stream.of("a", "b")
                .filter(shortOnly ? Recorder.rejecting("b") : Recorder.acceptAll())
                .count();
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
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
 * Blind acceptance tests for {@code bradley.FIELD_WRITES_STRICT}, derived from
 * {@code docs/history/contracts/P2.11.md} only. The strict form deletes the instructions that produced the
 * value, so a side-effecting value expression does not run, and refuses (rather than guesses) when the
 * value expression spans a jump target.
 */
class FieldWritesStrictMutatorTest {

    @Test
    void theStrictFormDoesNotEvaluateTheValueExpression() throws Exception {
        // spec: P2.11#O4 — under the strict id, bump() does not run (the value-producing instruction is
        // deleted) and the field is unchanged.
        final MutationDetails details = inMethod(mutants(FieldWritesStrictMutator.ID, SideEffectFixture.class), "run");
        final Class<?> loaded = mutantClass(FieldWritesStrictMutator.ID, SideEffectFixture.class, details);
        final int mutated = (Integer) callInstance(loaded, "run");
        assertEquals(1, mutated, "the field is unchanged (prior value 1), the write removed");
        assertEquals(0, FieldWriteProbe.calls, "strict deletes the value expression, so bump() never runs");
    }

    @Test
    void aSiteWhoseValueSpansAJumpTargetIsRefusedAndNamed() {
        // spec: P2.11#O8 — a ternary value expression spans a jump target: the swap id still mutates
        // (the precondition), the strict id emits no mutant and one diagnostic naming the site.
        assertEquals(1, mutants(FieldWritesMutator.ID, O8Fixture.class).size(),
                "precondition: the swap id matches the ternary site");

        final List<String> logged = new ArrayList<>();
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
            found = mutants(FieldWritesStrictMutator.ID, O8Fixture.class);
        } finally {
            log.removeHandler(handler);
        }

        assertEquals(0, found.size(), "a site whose value spans a jump target must not be mutated, got: " + found);
        assertEquals(1, logged.size(), "exactly one diagnostic, got: " + logged);
        assertTrueContains(logged.get(0), "jump target", logged);
        assertTrueContains(logged.get(0), "O8Fixture", logged);
        assertTrueContains(logged.get(0), "run", logged);
    }

    @Test
    void aChainedAssignmentValueIsRefusedAndNamed() {
        // spec: P2.11 — amendment A1: a value shared across a chained assignment (this.x = this.y = v)
        // is produced once and DUP'd; deleting it corrupts the sibling write, so the strict form
        // refuses each site rather than rewrite it.
        final List<String> logged = new ArrayList<>();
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
            found = mutants(FieldWritesStrictMutator.ID, ChainedFixture.class);
        } finally {
            log.removeHandler(handler);
        }

        assertEquals(0, found.size(), "chained assignment must not be strict-mutated, got: " + found);
        assertEquals(2, logged.size(), "one diagnostic per refused write, got: " + logged);
        assertTrueContains(logged.get(0), "chained assignment", logged);
        assertTrueContains(logged.get(0), "ChainedFixture", logged);
    }

    @Test
    void aNewObjectValueIsStillMutatedNotRefused() throws Exception {
        // spec: P2.11 — amendment A1: a `new X()` value uses DUP for object construction (NEW; DUP;
        // INVOKESPECIAL), not for sharing a value across writes; the strict form must delete the whole
        // construction, not mistake the DUP for a chained assignment.
        final List<MutationDetails> found = mutants(FieldWritesStrictMutator.ID, NewObjectFixture.class);
        assertEquals(1, found.size(), "a `new` value must still be mutated, got: " + found);
        final Class<?> loaded = mutantClass(FieldWritesStrictMutator.ID, NewObjectFixture.class, found.get(0));
        assertEquals(null, callInstance(loaded, "run"), "the field keeps its prior value (null), the `new` deleted");
    }

    @Test
    void everyEmittedStrictMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.11#I1 — deleting the value-producing instructions must still leave a class the JVM
        // verifier accepts, including on a two-slot value.
        final List<MutationDetails> found = mutants(FieldWritesStrictMutator.ID, SideEffectFixture.class);
        assertFalse(found.isEmpty(), "the side-effect fixture must emit a strict mutant");
        for (final MutationDetails details : found) {
            final Class<?> loaded = mutantClass(FieldWritesStrictMutator.ID, SideEffectFixture.class, details);
            assertEquals(SideEffectFixture.class.getName(), loaded.getName());
        }
    }

    // ---------------------------------------------------------------- harness

    private static MutationEngineConfiguration configuration(final String id) {
        final MethodMutatorFactory factory;
        if (FieldWritesMutator.ID.equals(id)) {
            factory = new FieldWritesMutator();
        } else if (FieldWritesStrictMutator.ID.equals(id)) {
            factory = new FieldWritesStrictMutator();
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

    private static List<MutationDetails> mutants(final String id, final Class<?> fixture) {
        return new GregorMutationEngine(configuration(id))
                .createMutator(FieldWritesStrictMutatorTest::bytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static Class<?> mutantClass(final String id, final Class<?> fixture,
            final MutationDetails details) throws Exception {
        final Mutant mutant = new GregorMutationEngine(configuration(id))
                .createMutator(FieldWritesStrictMutatorTest::bytes)
                .getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(FieldWritesStrictMutatorTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String requested, final boolean resolve)
                    throws ClassNotFoundException {
                if (!name.equals(requested)) {
                    return super.loadClass(requested, resolve);
                }
                synchronized (getClassLoadingLock(requested)) {
                    final Class<?> loaded = findLoadedClass(requested);
                    return null == loaded ? defineClass(requested, bytes, 0, bytes.length) : loaded;
                }
            }
        };
        return Class.forName(name, true, loader);
    }

    private static MutationDetails inMethod(final List<MutationDetails> found, final String method) {
        for (final MutationDetails details : found) {
            if (method.equals(details.getMethod())) {
                return details;
            }
        }
        throw new AssertionError("no mutant in method " + method + ": " + found);
    }

    private static Object callInstance(final Class<?> type, final String method) throws Exception {
        final Constructor<?> constructor = type.getDeclaredConstructor();
        constructor.setAccessible(true);
        final Object instance = constructor.newInstance();
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(instance);
    }

    private static Optional<byte[]> bytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = FieldWritesStrictMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void assertTrueContains(final String haystack, final String needle,
            final List<String> logged) {
        if (!haystack.contains(needle)) {
            throw new AssertionError("expected diagnostic to contain \"" + needle + "\", got: " + logged);
        }
    }
}

/** A value expression that spans a jump target (a ternary): the strict form must refuse this site. */
final class O8Fixture {

    private int x;

    int run(boolean cond) {
        x = cond ? a() : b();
        return x;
    }

    static int a() {
        return 1;
    }

    static int b() {
        return 2;
    }
}

/** A value constructed with {@code new}: the DUP here is object construction, not value sharing. */
final class NewObjectFixture {

    private Object field;

    Object run() {
        field = new Object();
        return field;
    }
}

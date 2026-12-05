/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.vararg;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.pitest.classinfo.ClassByteArraySource;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Mutant;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;

/**
 * Shared PIT-driving harness for the argument-count family (P2.9). Drives {@link GregorMutationEngine}
 * with the given factories, enumerates mutants with {@link Mutater#findMutations}, generates and loads
 * them in a throw-away class loader so the JVM verifier decides legality, and invokes a static fixture
 * method. The two factories are parameters because P2.9 spans two directions, and the shared rows
 * (O5-O15) run both. Derived from the {@code PredicateMutatorHarness} idiom.
 */
abstract class VarargMutatorHarness {

    static final MethodMutatorFactory REMOVE = new RemoveLastVarargMutator();
    static final MethodMutatorFactory ADD = new AddLastVarargMutator();

    private static Mutater mutater(final MethodMutatorFactory... factories) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return List.of(factories);
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(VarargMutatorHarness::classBytes);
    }

    static List<MutationDetails> mutantsOf(final Class<?> fixture,
            final MethodMutatorFactory... factories) {
        return mutater(factories).findMutations(ClassName.fromString(fixture.getName()));
    }

    static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details,
            final MethodMutatorFactory... factories) throws Exception {
        final Mutant mutant = mutater(factories).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    static Object call(final Class<?> type, final String method) throws Exception {
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(null);
    }

    static void assertEveryMutantVerifies(final Class<?> fixture,
            final MethodMutatorFactory... factories) throws Exception {
        final List<MutationDetails> found = mutantsOf(fixture, factories);
        assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
        for (final MutationDetails details : found) {
            final Mutant mutant = mutater(factories).getMutation(details.getId());
            final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
            assertEquals(fixture.getName(), loaded.getName());
            assertFalse(loaded.isInterface());
        }
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(VarargMutatorHarness.class.getClassLoader()) {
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

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = VarargMutatorHarness.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

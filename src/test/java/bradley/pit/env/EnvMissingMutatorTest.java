/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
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
 * Blind acceptance tests for {@code ENV_MISSING}, derived from {@code docs/history/contracts/P2.5.md} only.
 */
class EnvMissingMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/env/EnvMissingMutatorTest.java";

    @Test
    void aSetVariableReadsNull() throws Exception {
        // spec: P2.5#O6, P2.5#I3 — System.getenv("PATH") becomes null (a pushed null, I3), so an
        // "== null" check that the unmutated run answers false now answers true.
        final boolean baseline = (Boolean) call(EnvMissingRow6Fixture.class, "run");
        assertFalse(baseline, "PATH is set in the process env, so the unmutated check is false");

        final boolean mutated = (Boolean) call(
                mutantClass(EnvMissingRow6Fixture.class, only(mutantsOf(EnvMissingRow6Fixture.class))), "run");

        assertTrue(mutated, "the mutant getenv must return null, not an empty string");
    }

    @Test
    void theWholeEnvironmentReadsEmpty() throws Exception {
        // spec: P2.5#O7 — System.getenv() becomes an empty map (size 0), not the real map minus one key.
        final int baseline = (Integer) call(EnvMissingRow7Fixture.class, "run");
        assertTrue(0 < baseline, "the process env has entries, so the unmutated map is non-empty");

        final int mutated = (Integer) call(
                mutantClass(EnvMissingRow7Fixture.class, only(mutantsOf(EnvMissingRow7Fixture.class))), "run");

        assertEquals(0, mutated, "the mutant map must be empty, not merely missing one key");
    }

    @Test
    void systemPropertiesAreNotMutated() throws Exception {
        // spec: P2.5#O11 — System.getProperty is out of scope, so only the getenv call mutates.
        final List<MutationDetails> found = mutantsOf(EnvMissingRow11Fixture.class);

        assertEquals(1, found.size(), "only the getenv call mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("getenv"),
                "the mutant must be the getenv call, not the getProperty call");
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new EnvMissingMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(EnvMissingMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(EnvMissingMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(EnvMissingMutatorTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String requested, final boolean resolve) throws ClassNotFoundException {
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

    private static Object call(final Class<?> type, final String method) throws Exception {
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(null);
    }

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = EnvMissingMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sourceLineAt(final int line) throws IOException {
        final List<String> lines = Files.readAllLines(Path.of(TEST_SOURCE));
        assertTrue(0 < line && line <= lines.size(), "reported line " + line + " is outside the source");
        return lines.get(line - 1).trim();
    }
}

final class EnvMissingRow6Fixture {

    private EnvMissingRow6Fixture() {
    }

    static boolean run() {
        return System.getenv("PATH") == null;
    }
}

final class EnvMissingRow7Fixture {

    private EnvMissingRow7Fixture() {
    }

    static int run() {
        return System.getenv().size();
    }
}

final class EnvMissingRow11Fixture {

    private EnvMissingRow11Fixture() {
    }

    static String run() {
        final String env = System.getenv("PATH");
        final String prop = System.getProperty("user.home");
        return env + prop;
    }
}

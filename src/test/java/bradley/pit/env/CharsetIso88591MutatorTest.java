/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit.env;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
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
 * Blind acceptance tests for {@code CHARSET_ISO_8859_1}, derived from {@code docs/history/contracts/P2.5.md} only.
 */
class CharsetIso88591MutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/env/CharsetIso88591MutatorTest.java";

    @Test
    void theIso88591CharsetDecodesTheByteToTheRealChar() throws Exception {
        // spec: P2.5#O15, P2.5#I3 — Charset.defaultCharset() becomes ISO-8859-1, so 0xE9 decodes to é
        // (a real char, not a replacement), distinct from the US-ASCII mutant at the same site.
        final String baseline = (String) call(CharsetIso88591Row1Fixture.class, "run");
        assertNotEquals("\u00e9", baseline, "the default charset must not already decode 0xE9 to é");

        final List<MutationDetails> found = mutantsOf(CharsetIso88591Row1Fixture.class);
        assertEquals(1, found.size(), "only the defaultCharset() site mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("defaultCharset"),
                "the mutant must be reported at the defaultCharset() call, not new String");

        final String mutated = (String) call(mutantClass(CharsetIso88591Row1Fixture.class, only(found)), "run");

        assertEquals("\u00e9", mutated, "ISO-8859-1 decodes 0xE9 to the real char é, not a replacement");
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new CharsetIso88591Mutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(CharsetIso88591MutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(CharsetIso88591MutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(CharsetIso88591MutatorTest.class.getClassLoader()) {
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
        try (InputStream in = CharsetIso88591MutatorTest.class.getResourceAsStream("/" + resource)) {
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

final class CharsetIso88591Row1Fixture {

    private CharsetIso88591Row1Fixture() {
    }

    static String run() {
        final Charset charset = Charset.defaultCharset();
        return new String(new byte[]{(byte) 0xE9}, charset);
    }
}

package bradley.pit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
import java.util.stream.IntStream;
import java.util.stream.Stream;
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
 * Blind acceptance tests for {@code SWAP_ALL_MATCH}, derived from {@code docs/contracts/P2.2.md} only.
 *
 * <p>The mutator is driven through PIT's own engine over fixture classes compiled into this test
 * source set: mutants are enumerated with {@link Mutater#findMutations}, then generated and loaded
 * in a throw-away class loader so that the JVM verifier, not a hand-rolled check, decides whether a
 * mutant is legal. Each test names the contract row it encodes — {@code P2.2#O<n>} for an obligation,
 * {@code P2.2#I<n>} for an invariant — in its {@code spec:} line.
 */
class SwapAllMatchMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/SwapAllMatchMutatorTest.java";

    @Test
    void aMixedPredicateFlipsTheQuantifierResult() throws Exception {
        // spec: P2.2#O9, P2.2#I4 — allMatch and anyMatch differ on a mixed predicate, so the name
        // rewrite flips the result while the call (and its predicate) still runs (I4).
        final boolean baseline = (Boolean) call(MatchRow1Fixture.class, "run");
        assertFalse(baseline, "allMatch over a mixed predicate is false");

        final boolean mutated = (Boolean) call(
                mutantClass(MatchRow1Fixture.class, only(mutantsOf(MatchRow1Fixture.class))), "run");

        assertTrue(mutated, "anyMatch over the same predicate is true");
    }

    @Test
    void aConstantTruePredicateLeavesTheMutantIndistinguishable() throws Exception {
        // spec: P2.2#O10 — allMatch and anyMatch agree when every element passes, so the mutant
        // survives.
        final boolean baseline = (Boolean) call(MatchRow2Fixture.class, "run");
        assertTrue(baseline);

        final List<MutationDetails> found = mutantsOf(MatchRow2Fixture.class);
        assertEquals(1, found.size(), "the site is still a matched site, got: " + found);

        final boolean mutated = (Boolean) call(mutantClass(MatchRow2Fixture.class, only(found)), "run");

        assertEquals(baseline, mutated, "a constant predicate cannot distinguish the two quantifiers");
    }

    @Test
    void aPrimitiveStreamWithTheSameNameYieldsNoMutant() throws Exception {
        // spec: P2.2#O11, P2.2#I5 — IntStream.allMatch is not owned by Stream, so matching on name
        // alone would over-match; the owner mismatch is left silently untouched (I5).
        final List<MutationDetails> found = mutantsOf(MatchRow3Fixture.class);

        assertEquals(1, found.size(), "only the Stream.allMatch site mutates, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("Stream.of"),
                "the single mutant must be the Stream site, not the IntStream site");
    }

    @Test
    void bothDirectionsAreRewritten() throws Exception {
        // spec: P2.2#O12 — the swap is symmetric: an allMatch site and an anyMatch site each yield a
        // mutant rewritten to the other quantifier.
        final List<MutationDetails> found = mutantsOf(MatchRow4Fixture.class);

        assertEquals(2, found.size(), "one mutant per site, got: " + found);
        assertNotEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "the two sites sit on different lines and must report so");

        final MutationDetails allSite = found.stream()
                .filter(d -> isLine(d, ".allMatch(")).findFirst().orElseThrow();
        final MutationDetails anySite = found.stream()
                .filter(d -> isLine(d, ".anyMatch(")).findFirst().orElseThrow();

        final List<?> fromAll = (List<?>) call(mutantClass(MatchRow4Fixture.class, allSite), "run");
        assertEquals(List.of(true, true), fromAll, "allMatch -> anyMatch flips the false to true");

        final List<?> fromAny = (List<?>) call(mutantClass(MatchRow4Fixture.class, anySite), "run");
        assertEquals(List.of(false, false), fromAny, "anyMatch -> allMatch flips the true to false");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.2#I3 — a mutant must load and link; verification is the JVM's, and a VerifyError is
        // an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(MatchRow1Fixture.class, MatchRow4Fixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Mutant mutant = mutater(SwapAllMatchMutatorTest::classBytes).getMutation(details.getId());
                final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new SwapAllMatchMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(SwapAllMatchMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(SwapAllMatchMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(SwapAllMatchMutatorTest.class.getClassLoader()) {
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
        try (InputStream in = SwapAllMatchMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean isLine(final MutationDetails details, final String needle) {
        try {
            return sourceLineAt(details.getLineNumber()).contains(needle);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String sourceLineAt(final int line) throws IOException {
        final List<String> lines = Files.readAllLines(testSource());
        assertTrue(0 < line && line <= lines.size(), "reported line " + line + " is outside the source");
        return lines.get(line - 1).trim();
    }

    private static Path testSource() {
        final Path fromModule = Path.of(TEST_SOURCE);
        if (Files.exists(fromModule)) {
            return fromModule;
        }
        return Path.of("pit-adapter", TEST_SOURCE);
    }
}

final class MatchRow1Fixture {

    private MatchRow1Fixture() {
    }

    static boolean run() {
        return Stream.of(1, 2, 3).allMatch(value -> value < 3);
    }
}

final class MatchRow2Fixture {

    private MatchRow2Fixture() {
    }

    static boolean run() {
        return Stream.of(1, 2, 3).allMatch(value -> 0 < value);
    }
}

final class MatchRow3Fixture {

    private MatchRow3Fixture() {
    }

    static boolean run() {
        final boolean fromStream = Stream.of(1, 2, 3).allMatch(value -> 0 < value);
        final boolean fromIntStream = IntStream.of(1, 2, 3).allMatch(value -> 0 < value);
        return fromStream && fromIntStream;
    }
}

final class MatchRow4Fixture {

    private MatchRow4Fixture() {
    }

    static List<Boolean> run() {
        final boolean all = Stream.of(1, 2, 3).allMatch(value -> value < 3);
        final boolean any = Stream.of(1, 2, 3).anyMatch(value -> value < 3);
        return List.of(all, any);
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 */
package bradley.pit.reactive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Observable;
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
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import reactor.core.publisher.Flux;

/**
 * Blind acceptance tests for SWAP_MAP, derived from docs/history/contracts/P2.10.md only.
 *
 * <p>The mutator is driven through PIT's engine over fixture classes compiled into this test
 * source set: mutants are enumerated with {@link Mutater#findMutations}, then generated and loaded
 * in a throw-away class loader so the JVM verifier, not a hand-rolled check, decides legality. The
 * reactive owners are the real Reactor/RxJava 3 classes (already test dependencies of this module);
 * the swap is a pure name rename with an identical descriptor, so the direction of each mutant is
 * read back from the emitted bytecode (the one combinator-name {@code invokevirtual}/interface
 * instruction) rather than inferred from behaviour, which the three combinators do not distinguish
 * deterministically on a synchronous source. Each test names the contract row it encodes —
 * {@code P2.10#O<n>} for an obligation, {@code P2.10#I<n>} for an invariant — in its {@code spec:}
 * line.
 */
class SwapMapMutatorTest {

    private static final Set<String> COMBINATORS = Set.of("concatMap", "flatMap", "switchMap");

    @Test
    void aFluxConcatMapSiteYieldsTwoRenamedMutants() {
        // spec: P2.10#O1, P2.10#I2 — concatMap yields exactly two mutants renamed to flatMap and
        // switchMap; the original name never appears.
        assertRenamesTo(FluxConcatMapFixture.class, Set.of("flatMap", "switchMap"));
    }

    @Test
    void aFluxFlatMapSiteYieldsTwoRenamedMutants() {
        // spec: P2.10#O2, P2.10#I2 — flatMap yields exactly two mutants renamed to concatMap and
        // switchMap, never flatMap itself.
        assertRenamesTo(FluxFlatMapFixture.class, Set.of("concatMap", "switchMap"));
    }

    @Test
    void aFluxSwitchMapSiteYieldsTwoRenamedMutants() {
        // spec: P2.10#O3, P2.10#I2 — switchMap yields exactly two mutants renamed to concatMap and
        // flatMap, never switchMap itself.
        assertRenamesTo(FluxSwitchMapFixture.class, Set.of("concatMap", "flatMap"));
    }

    @Test
    void anRxJavaObservableConcatMapSiteIsMatched() {
        // spec: P2.10#O4, P2.10#I2 — the RxJava 3 Observable owner is matched the same as Reactor.
        assertRenamesTo(ObservableConcatMapFixture.class, Set.of("flatMap", "switchMap"));
    }

    @Test
    void anRxJavaFlowableFlatMapSiteIsMatched() {
        // spec: P2.10#O5, P2.10#I2 — the RxJava 3 Flowable owner is matched.
        assertRenamesTo(FlowableFlatMapFixture.class, Set.of("concatMap", "switchMap"));
    }

    @Test
    void aHandRolledOwnerWithConcatMapYieldsNoMutant() {
        // spec: P2.10#O6, P2.10#I4 — a concatMap on a non-reactive owner is left silently untouched.
        assertEquals(0, mutantsOf(HandRolledConcatMapFixture.class).size(),
                "a concatMap call on a hand-rolled owner must yield no mutant (O6)");
    }

    @Test
    void nonCombinatorMethodsOnFluxYieldNoMutant() {
        // spec: P2.10#O7, P2.10#I4 — map and filter on the reactive owner are not combinators.
        assertEquals(0, mutantsOf(MapFilterFixture.class).size(),
                "map/filter calls on Flux must yield no mutant (O7)");
    }

    @Test
    void thePrefetchOverloadYieldsNoMutant() {
        // spec: P2.10#O8, P2.10#I4 — the two-argument concatMap(Function,int) overload is out of
        // scope; only the single-argument site yields its two mutants.
        assertEquals(2, mutantsOf(PrefetchOverloadFixture.class).size(),
                "the single-argument concatMap yields exactly two mutants and the prefetch overload none (O8)");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.10#O9, P2.10#I1, P2.10#I3 — a mutant must load and link; only the name changes, so
        // owner, descriptor, receiver and arguments stay verifier-consistent.
        for (final Class<?> fixture : List.of(FluxConcatMapFixture.class, FluxFlatMapFixture.class,
                FluxSwitchMapFixture.class, ObservableConcatMapFixture.class,
                FlowableFlatMapFixture.class, TwoSiteFixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Mutant mutant = mutater().getMutation(details.getId());
                final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }

    @Test
    void aFlatMapBesideAMapYieldsOnlyTheFlatMapMutants() {
        // spec: P2.10#O10, P2.10#I4 — the flatMap call yields its two mutants; the map call yields
        // none, so the total is two and both rename away from flatMap.
        assertRenamesTo(FlatMapAndMapFixture.class, Set.of("concatMap", "switchMap"));
    }

    @Test
    void multipleSitesStreamIndependently() {
        // spec: P2.10#I5 — two combinator sites stream independently in one pass: two mutants each,
        // no buffering collapse.
        assertEquals(4, mutantsOf(TwoSiteFixture.class).size(),
                "two combinator sites must yield two mutants each in one streaming pass (I5)");
    }

    // ---------------------------------------------------------------- harness

    private static void assertRenamesTo(final Class<?> fixture, final Set<String> expected) {
        final List<MutationDetails> found = mutantsOf(fixture);
        assertEquals(2, found.size(), "exactly two mutants per site (I2), got: " + found);
        final Set<String> names = new TreeSet<>();
        for (final MutationDetails details : found) {
            names.addAll(combinatorNamesIn(mutater().getMutation(details.getId()).getBytes()));
        }
        assertEquals(expected, names,
                "the two mutants rename to the other two combinators, never the original name");
    }

    /** The combinator names invoked by a (possibly mutated) class, read from its bytecode. */
    private static Set<String> combinatorNamesIn(final byte[] bytes) {
        final Set<String> names = new TreeSet<>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name, final String desc,
                    final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(final int opcode, final String owner, final String name,
                            final String descriptor, final boolean isInterface) {
                        if ((opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE)
                                && COMBINATORS.contains(name)) {
                            names.add(name);
                        }
                    }
                };
            }
        }, 0);
        return names;
    }

    private static Mutater mutater() {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new SwapMapMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(SwapMapMutatorTest::classBytes);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater().findMutations(ClassName.fromString(fixture.getName()));
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(SwapMapMutatorTest.class.getClassLoader()) {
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
        try (InputStream in = SwapMapMutatorTest.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

final class FluxConcatMapFixture {

    private FluxConcatMapFixture() {
    }

    static Object run() {
        return Flux.just(1).concatMap(x -> Flux.just(x));
    }
}

final class FluxFlatMapFixture {

    private FluxFlatMapFixture() {
    }

    static Object run() {
        return Flux.just(1).flatMap(x -> Flux.just(x));
    }
}

final class FluxSwitchMapFixture {

    private FluxSwitchMapFixture() {
    }

    static Object run() {
        return Flux.just(1).switchMap(x -> Flux.just(x));
    }
}

final class ObservableConcatMapFixture {

    private ObservableConcatMapFixture() {
    }

    static Object run() {
        return Observable.just(1).concatMap(x -> Observable.just(x));
    }
}

final class FlowableFlatMapFixture {

    private FlowableFlatMapFixture() {
    }

    static Object run() {
        return Flowable.just(1).flatMap(x -> Flowable.just(x));
    }
}

final class HandRolledConcatMapFixture {

    private HandRolledConcatMapFixture() {
    }

    static Object run() {
        return new HandRolledConcatMap().concatMap(x -> new HandRolledConcatMap());
    }
}

final class HandRolledConcatMap {

    HandRolledConcatMap concatMap(java.util.function.Function<Object, HandRolledConcatMap> fn) {
        return this;
    }
}

final class MapFilterFixture {

    private MapFilterFixture() {
    }

    static Object run() {
        return Flux.just(1).map(x -> x + 1).filter(x -> x > 0);
    }
}

final class PrefetchOverloadFixture {

    private PrefetchOverloadFixture() {
    }

    static Object run() {
        return Flux.just(1).concatMap(x -> Flux.just(x), 2).concatMap(x -> Flux.just(x));
    }
}

final class FlatMapAndMapFixture {

    private FlatMapAndMapFixture() {
    }

    static Object run() {
        return Flux.just(1).flatMap(x -> Flux.just(x)).map(x -> x + 1);
    }
}

final class TwoSiteFixture {

    private TwoSiteFixture() {
    }

    static Object run() {
        return Flux.just(1).concatMap(x -> Flux.just(x)).flatMap(x -> Flux.just(x));
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassByteArraySource;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * P2.4 Amendment 1 (O15) — where the screening mutant registers. A buffering co-mutator replays the
 * method at its own {@code visitEnd}, after the shared line/block trackers have run to the method's
 * end; the screening registration must still land at the entry, the entry stamp must stay inside
 * screening's own registration, and no other mutant's position may depend on the composition.
 * Converted from the untracked {@code RegistrationProbeTest} diagnostic whose printed evidence
 * established the three properties.
 */
class ScreeningRegistrationTest {

    @Test
    void screeningRegistersAtTheMethodEntryInBothCompositions() throws Exception {
        // spec: P2.4#O15 — a buffering co-mutator replays the body at its own visitEnd, by which
        // point the shared trackers have run to the method's end; registering at the decision point
        // stamps the screening mutant at the last block/line, and an untested last statement then
        // reads NO_COVERAGE on a method that is tested.
        final Map<String, Integer> entry = entryLines();
        for (final List<MethodMutatorFactory> composition
                : List.of(allFactories(), withoutAkka(allFactories()))) {
            for (final MutationDetails d : run(composition)) {
                if (d.getMutator().startsWith("bradley.SCREENING")) {
                    assertTrue(d.getBlocks().contains(0),
                            "the entry block (0) is expected for " + d.getMutator() + " at "
                                    + d.getMethod() + ", got " + d.getBlocks());
                    final Integer expected = entry.get(d.getMethod());
                    assertTrue(null != expected, "no line table for " + d.getMethod());
                    assertEquals(expected.intValue(), d.getLineNumber(),
                            "the entry line is expected for " + d.getMutator() + " at "
                                    + d.getMethod());
                }
            }
        }
    }

    @Test
    void noMutantRegistrationDependsOnTheComposition() throws Exception {
        // spec: P2.4#O15 — the buffering replay must not shift any other mutant's registration:
        // every mutant found in both compositions reports the same blocks and the same line.
        final List<MethodMutatorFactory> all = allFactories();
        final Map<MutationIdentifier, MutationDetails> full = byId(run(all));
        final Map<MutationIdentifier, MutationDetails> without = byId(run(withoutAkka(all)));
        for (final MutationDetails d : full.values()) {
            final MutationDetails match = without.get(d.getId());
            if (null == match) {
                fail("only-in-full: " + d.getMutator() + " at " + d.getMethod()
                        + " blocks=" + d.getBlocks() + " line=" + d.getLineNumber());
            }
            assertEquals(match.getBlocks(), d.getBlocks(),
                    "blocks differ for " + d.getMutator() + " at " + d.getMethod());
            assertEquals(match.getLineNumber(), d.getLineNumber(),
                    "line differs for " + d.getMutator() + " at " + d.getMethod());
        }
        assertEquals(full.size(), without.size(), "the composition changed the mutant count");
    }

    @Test
    void theEntryStampDoesNotLeakIntoInnerMutators() throws Exception {
        // spec: P2.4#O15 — stamping the entry at the decision point leaked the entry block/line
        // into every inner operator, because they register after the decision; the deep-site
        // mutators must keep their own blocks.
        final List<MutationDetails> full = run(allFactories());
        assertNotAtEntry(full, "chained", "bradley.REMOVE_CHAINED_CALL");
        assertNotAtEntry(full, "bothPositive", "bradley.REMOVE_CHAINED_CALL");
        assertNotAtEntry(full, "countPositive", "bradley.REMOVE_STREAM_FILTER");
        assertNotAtEntry(full, "sum3", "bradley.REMOVE_LAST_VARARG");
        assertNotAtEntry(full, "sum3", "bradley.ADD_LAST_VARARG");
    }

    // ---------------------------------------------------------------- assertions

    private static void assertNotAtEntry(final List<MutationDetails> found,
            final String method, final String mutator) {
        final List<MutationDetails> matches = found.stream()
                .filter(d -> method.equals(d.getMethod()) && mutator.equals(d.getMutator()))
                .collect(Collectors.toList());
        assertFalse(matches.isEmpty(), method + " must yield a " + mutator + " mutant");
        for (final MutationDetails d : matches) {
            assertFalse(d.getBlocks().contains(0), mutator + " at " + method
                    + " must keep its own block, got the entry stamp: " + d.getBlocks());
        }
    }

    // ---------------------------------------------------------------- harness

    /** The first source line of every method, from the fixture's line-number table. */
    private static Map<String, Integer> entryLines() {
        final Map<String, Integer> entry = new HashMap<>();
        final ClassReader reader = new ClassReader(bytes(RegistrationFixture.class).get());
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name,
                    final String descriptor, final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitLineNumber(final int line, final Label start) {
                        entry.merge(name, line, Math::min);
                    }
                };
            }
        }, 0);
        return entry;
    }

    private static List<MethodMutatorFactory> allFactories() throws Exception {
        try (InputStream in = ScreeningRegistrationTest.class.getResourceAsStream(
                "/META-INF/services/" + MethodMutatorFactory.class.getName())) {
            final List<MethodMutatorFactory> all = new ArrayList<>();
            for (final String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .lines().toArray(String[]::new)) {
                final String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    all.add((MethodMutatorFactory) Class.forName(trimmed)
                            .asSubclass(MethodMutatorFactory.class)
                            .getDeclaredConstructor().newInstance());
                }
            }
            return all;
        }
    }

    private static List<MethodMutatorFactory> withoutAkka(final List<MethodMutatorFactory> all) {
        return all.stream()
                .filter(f -> !"bradley.SWAP_MAP_AKKA".equals(f.getGloballyUniqueId()))
                .collect(Collectors.toList());
    }

    private static Map<MutationIdentifier, MutationDetails> byId(
            final List<MutationDetails> found) {
        final Map<MutationIdentifier, MutationDetails> map = new HashMap<>();
        for (final MutationDetails d : found) {
            map.put(d.getId(), d);
        }
        return map;
    }

    private static List<MutationDetails> run(final List<MethodMutatorFactory> factories) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return factories;
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        final ClassByteArraySource source = candidate ->
                candidate.replace('/', '.').equals(RegistrationFixture.class.getName())
                        ? bytes(RegistrationFixture.class)
                        : bytes(ScreeningMutatorTest.class);
        final Mutater mutater = new GregorMutationEngine(configuration).createMutator(source);
        return mutater.findMutations(ClassName.fromString(RegistrationFixture.class.getName()));
    }

    private static Optional<byte[]> bytes(final Class<?> type) {
        try (InputStream in = type.getResourceAsStream(
                "/" + type.getName().replace('.', '/') + ".class")) {
            return Optional.of(in.readAllBytes());
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- fixture

    static final class RegistrationFixture {

        private int counter;

        int branch(final int x) {
            if (x > 0) {
                return x * 2;
            }
            return -1;
        }

        // FIELD_WRITES (inner) + SCREENING_ZERO (int return)
        int bump() {
            counter = counter + 1;
            return counter;
        }

        // REMOVE_STREAM_FILTER (inner) + SCREENING_ZERO (long return)
        long countPositive(final List<Integer> xs) {
            return xs.stream().filter(x -> x > 0).count();
        }

        // REMOVE_CHAINED_CALL (inner) + SCREENING_EMPTY (String return)
        @SuppressWarnings("UnnecessaryStringBuilder")
        String chained() {
            return new StringBuilder().append("a").append("b").toString();
        }

        // REMOVE_PREDICATE_AND (inner) + SCREENING_BOOLEAN (boolean return)
        boolean bothPositive(final int x, final Predicate<Integer> p) {
            return p.and(y -> y > 0).test(x);
        }

        // REMOVE_LAST_VARARG (inner) + SCREENING_ZERO (int return)
        int sum3() {
            return addUp(1, 2, 3);
        }

        static int addUp(final int... xs) {
            int s = 0;
            for (final int x : xs) {
                s += x;
            }
            return s;
        }

        // SWAP_PARAMS (OUTER control) + SCREENING_ZERO (int return)
        int combine(final int a, final int b) {
            return pick(a, b);
        }

        static int pick(final int a, final int b) {
            return a - b;
        }
    }
}

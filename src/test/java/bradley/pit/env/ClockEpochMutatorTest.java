/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */

package bradley.pit.env;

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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.GregorianCalendar;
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
 * Blind acceptance tests for {@code CLOCK_EPOCH}, derived from {@code docs/history/contracts/P2.5.md} only.
 */
class ClockEpochMutatorTest {

    private static final String TEST_SOURCE = "src/test/java/bradley/pit/env/ClockEpochMutatorTest.java";

    @Test
    void theEpochInstantReplacesImplicitNow() throws Exception {
        // spec: P2.5#O1, P2.5#I2, P2.5#I3 — Instant.now() is replaced by Instant.EPOCH itself, not a
        // captured "now" or a nearby constant (I2 substitution, I3 type-correct epoch Instant).
        final Instant baseline = (Instant) call(ClockEpochRow1Fixture.class, "run");
        assertNotEquals(Instant.EPOCH, baseline, "the unmutated fixture must not already read the epoch");

        final Instant mutated = (Instant) call(
                mutantClass(ClockEpochRow1Fixture.class, only(mutantsOf(ClockEpochRow1Fixture.class))), "run");

        assertEquals(Instant.EPOCH, mutated, "the mutant must be the exact epoch instant");
    }

    @Test
    void theLongClocksReturnZero() throws Exception {
        // spec: P2.5#O2 — both long-returning clock reads substitute exactly 0L, not a captured "now".
        assertEquals(0L, (long) (Long) call(mutantClass(ClockEpochMillisFixture.class,
                only(mutantsOf(ClockEpochMillisFixture.class))), "run"),
                "currentTimeMillis() must become 0L");
        assertEquals(0L, (long) (Long) call(mutantClass(ClockEpochNanosFixture.class,
                only(mutantsOf(ClockEpochNanosFixture.class))), "run"),
                "nanoTime() must become 0L");
    }

    @Test
    void localDateNowReturnsEpochDay() throws Exception {
        // spec: P2.5#O3 — LocalDate.now() becomes 1970-01-01 (ofEpochDay(0)), not a re-invoked now().
        final LocalDate mutated = (LocalDate) call(mutantClass(ClockEpochLocalDateFixture.class,
                only(mutantsOf(ClockEpochLocalDateFixture.class))), "run");

        assertEquals(LocalDate.ofEpochDay(0), mutated, "the mutant date must be the epoch day, 1970-01-01");
    }

    @Test
    void calendarReadsEpochYear() throws Exception {
        // spec: P2.5#O16 — Calendar.getInstance() and new GregorianCalendar() both read the year 1970.
        assertEquals(1970, (int) (Integer) call(mutantClass(ClockEpochCalendarFixture.class,
                only(mutantsOf(ClockEpochCalendarFixture.class))), "run"),
                "Calendar.getInstance() must read the epoch year");
        assertEquals(1970, (int) (Integer) call(mutantClass(ClockEpochGregorianFixture.class,
                only(mutantsOf(ClockEpochGregorianFixture.class))), "run"),
                "new GregorianCalendar() must read the epoch year");
    }

    @Test
    void explicitClockArgumentYieldsNoMutant() throws Exception {
        // spec: P2.5#O9, P2.5#I4 — Instant.now(Clock) takes an explicit clock, so only the no-arg
        // Instant.now() site mutates.
        final List<MutationDetails> found = mutantsOf(ClockEpochExplicitFixture.class);

        assertEquals(1, found.size(), "only the implicit now() may mutate, got: " + found);
        assertTrue(sourceLineAt(found.get(0).getLineNumber()).contains("Instant.now()"),
                "the single mutant must be the no-arg site, not the now(Clock) site");
    }

    @Test
    void aUserMethodNamedNowYieldsNoMutant() throws Exception {
        // spec: P2.5#O10 — matching on the name "now" alone must not rewrite a non-JDK method.
        final List<MutationDetails> found = mutantsOf(ClockEpochUserMethodFixture.class);

        assertTrue(found.isEmpty(), "a user method named now() is not a clock read, got: " + found);
    }

    @Test
    void twoNowCallsOnOneLineYieldDistinctMutants() throws Exception {
        // spec: P2.5#O12, P2.5#I6 — two Instant.now() calls on one line are two mutants reported with
        // distinct identifiers (ordinals), not collapsed to one position.
        final List<MutationDetails> found = mutantsOf(ClockEpochTwoOnOneLineFixture.class);

        assertEquals(2, found.size(), "both now() sites on the line must be reported, got: " + found);
        assertEquals(found.get(0).getLineNumber(), found.get(1).getLineNumber(),
                "precondition: both calls are on one line");
        assertNotEquals(found.get(0).getId(), found.get(1).getId(),
                "same line, so the identifiers must differ by ordinal");
    }

    @Test
    void staticAndInstanceCallsBothMutate() throws Exception {
        // spec: P2.5#O13 — the environment read does not depend on receiver access, so a static and an
        // instance method each yield a mutant.
        final List<MutationDetails> found = mutantsOf(ClockEpochStaticInstanceFixture.class);

        assertEquals(2, found.size(), "both the static and the instance read must mutate, got: " + found);
    }

    @Test
    void aBridgeMethodYieldsNoMutant() throws Exception {
        // spec: P2.5#O14 — a generic subclass's compiler-generated bridge is synthetic code the user
        // cannot edit, so the mutant count must exclude it.
        final List<MutationDetails> found = mutantsOf(ClockEpochBridgeFixture.class);

        assertEquals(1, found.size(), "only the user-written method may be mutated, got: " + found);
        assertFalse(found.get(0).getId().getLocation().getMethodDesc().endsWith(")Ljava/lang/Object;"),
                "the mutant is attributed to the bridge method");
    }

    @Test
    void everyEmittedMutantPassesTheJvmVerifier() throws Exception {
        // spec: P2.5#I1 — a mutant must load and link; verification is the JVM's, and a VerifyError is
        // an operator defect, never a test finding.
        for (final Class<?> fixture : List.of(ClockEpochRow1Fixture.class, ClockEpochMillisFixture.class,
                ClockEpochLocalDateFixture.class, ClockEpochCalendarFixture.class,
                ClockEpochTwoOnOneLineFixture.class, ClockEpochStaticInstanceFixture.class)) {
            final List<MutationDetails> found = mutantsOf(fixture);
            assertFalse(found.isEmpty(), "fixture must emit mutants: " + fixture.getName());
            for (final MutationDetails details : found) {
                final Mutant mutant = mutater(ClockEpochMutatorTest::classBytes).getMutation(details.getId());
                final Class<?> loaded = define(fixture.getName(), mutant.getBytes());
                assertEquals(fixture.getName(), loaded.getName());
                assertFalse(loaded.isInterface());
            }
        }
    }

    @Test
    void aSuperConstructorCallYieldsNoMutant() throws Exception {
        // spec: P2.5#O17 — a subclass constructor's super() compiles to INVOKESPECIAL <init> with no
        // matching `new`; it is constructor delegation, not a `new Date()` clock read, and must not
        // mutate (a mutant here would corrupt the stack and fail verification).
        final List<MutationDetails> found = mutantsOf(ClockEpochDateSubclassFixture.class);

        assertTrue(found.isEmpty(), "super() is not a new Date() clock site, got: " + found);
    }

    // ---------------------------------------------------------------- harness

    private static Mutater mutater(final ClassByteArraySource source) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(new ClockEpochMutator());
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(source);
    }

    private static List<MutationDetails> mutantsOf(final Class<?> fixture) {
        return mutater(ClockEpochMutatorTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    private static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details) throws Exception {
        final Mutant mutant = mutater(ClockEpochMutatorTest::classBytes).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    private static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(ClockEpochMutatorTest.class.getClassLoader()) {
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
        try (InputStream in = ClockEpochMutatorTest.class.getResourceAsStream("/" + resource)) {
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

final class ClockEpochRow1Fixture {

    private ClockEpochRow1Fixture() {
    }

    static Instant run() {
        return Instant.now();
    }
}

final class ClockEpochMillisFixture {

    private ClockEpochMillisFixture() {
    }

    static long run() {
        return System.currentTimeMillis();
    }
}

final class ClockEpochNanosFixture {

    private ClockEpochNanosFixture() {
    }

    static long run() {
        return System.nanoTime();
    }
}

final class ClockEpochLocalDateFixture {

    private ClockEpochLocalDateFixture() {
    }

    @SuppressWarnings("JavaTimeDefaultTimeZone")
    static LocalDate run() {
        return LocalDate.now();
    }
}

final class ClockEpochCalendarFixture {

    private ClockEpochCalendarFixture() {
    }

    static int run() {
        return Calendar.getInstance().get(Calendar.YEAR);
    }
}

final class ClockEpochGregorianFixture {

    private ClockEpochGregorianFixture() {
    }

    static int run() {
        return new GregorianCalendar().get(Calendar.YEAR);
    }
}

final class ClockEpochExplicitFixture {

    private static final Clock FIXED = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    private ClockEpochExplicitFixture() {
    }

    static Instant run() {
        final Instant implicit = Instant.now();
        final Instant explicit = Instant.now(FIXED);
        return explicit.isAfter(implicit) ? explicit : implicit;
    }
}

final class ClockEpochUserMethodFixture {

    private ClockEpochUserMethodFixture() {
    }

    static long run() {
        return now();
    }

    static long now() {
        return 42L;
    }
}

final class ClockEpochTwoOnOneLineFixture {

    private ClockEpochTwoOnOneLineFixture() {
    }

    static List<Instant> run() {
        return List.of(Instant.now(), Instant.now());
    }
}

final class ClockEpochStaticInstanceFixture {

    static Instant staticNow() {
        return Instant.now();
    }

    Instant instanceNow() {
        return Instant.now();
    }
}

interface ClockBridgeBox<T> {

    T value();
}

/** Generic subclass: javac emits a bridge method that delegates to {@link #value()}. */
final class ClockEpochBridgeFixture implements ClockBridgeBox<Instant> {

    @Override
    public Instant value() {
        return Instant.now();
    }
}

/** A {@code java.util.Date} subclass whose constructor delegates via {@code super()}, not {@code new}. */
@SuppressWarnings("JavaUtilDate")
final class ClockEpochDateSubclassFixture extends java.util.Date {

    private static final long serialVersionUID = 1L;

    private ClockEpochDateSubclassFixture() {
        super();
    }
}

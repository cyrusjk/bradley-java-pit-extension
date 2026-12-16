/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit acceptance tests for the glob-exclusion matcher (contract P3.5), derived from
 * {@code docs/history/contracts/P3.5.md}. The vocabulary is PIT's own {@code Glob}: full-string matching,
 * {@code *} any characters, {@code ?} one character, {@code **.} zero or more packages, a leading
 * {@code ~} a raw regex — verified against the PIT 1.30.2 source, no second dialect.
 */
class GlobExclusionsTest {

    @Test
    void aClassLanePatternExcludesTheNamedClassAndItsPackageGlobReach() {
        // spec: P3.5#O1, P3.5#I3 — the dotted class name is one target string: an exact pattern
        // matches it, a package glob matches it and its nested classes (* crosses . and $), and
        // the match is full-string — a prefix or contains would over-match.
        assertEquals("com.example.Foo",
                GlobExclusions.of(List.of("com.example.Foo")).match("com.example.Foo", "run"));
        GlobExclusions packageGlob = GlobExclusions.of(List.of("com.example.*"));
        assertEquals("com.example.*", packageGlob.match("com.example.Foo", "run"));
        assertEquals("com.example.*", packageGlob.match("com.example.Foo$Inner", "run"),
                "a nested class matches a package glob, exactly as under PIT's class globs");
        assertNull(GlobExclusions.of(List.of("com.example.Foo")).match("com.example.FooX", "run"),
                "full-string matching: Foo does not match FooX");
        assertNull(GlobExclusions.of(List.of("com.example")).match("com.example.Foo", "run"),
                "full-string matching: a package prefix alone matches nothing");
    }

    @Test
    void theMethodLaneIsTheClassQualifiedAddressNotTheBareMethodName() {
        // spec: P3.5#O2, P3.5#I3 — the second target string is ClassName#methodName: an exact
        // address matches; a bare method name does NOT (that is PIT's excludedMethods lane, which
        // a class-qualified pattern must not duplicate); *#method reaches any class's method.
        assertEquals("com.example.Foo#run",
                GlobExclusions.of(List.of("com.example.Foo#run"))
                        .match("com.example.Foo", "run"));
        assertNull(GlobExclusions.of(List.of("run")).match("com.example.Foo", "run"),
                "a bare method name matches neither lane — the address is class-qualified");
        assertEquals("*#run", GlobExclusions.of(List.of("*#run")).match("com.example.Foo", "run"));
        assertNull(GlobExclusions.of(List.of("com.example.Foo#*")).match("com.example.Bar", "run"),
                "the address lane is class-scoped: Foo#* does not reach Bar#run");
    }

    @Test
    void aNonMatchingPatternMatchesNeitherLane() {
        // spec: P3.5#O3 — a pattern that matches neither the class name nor the address matches
        // nothing: no unanchored drift, no ? widened to .*.
        GlobExclusions exclusions =
                GlobExclusions.of(List.of("com.other.*", "com.example.Bar#run"));
        assertNull(exclusions.match("com.example.Foo", "run"));
        assertNull(GlobExclusions.of(List.of("com.example.?o")).match("com.example.Foo", "run"),
                "? matches exactly one character: ?o is two, Foo is three — no match");
        assertEquals("com.example.??o",
                GlobExclusions.of(List.of("com.example.??o")).match("com.example.Foo", "run"),
                "??o is two any-characters plus o — three — which reaches Foo");
    }

    @Test
    void theFirstPatternInConfiguredOrderIsTheReason() {
        // spec: P3.5#O4, P3.5#I3 — overlapping patterns exclude once, and the recorded reason is
        // the first in configured order: it flips with the order, not with set iteration.
        GlobExclusions firstA = GlobExclusions.of(List.of("com.example.*", "com.example.Foo"));
        assertEquals("com.example.*", firstA.match("com.example.Foo", "run"));
        GlobExclusions firstB = GlobExclusions.of(List.of("com.example.Foo", "com.example.*"));
        assertEquals("com.example.Foo", firstB.match("com.example.Foo", "run"));
    }

    @Test
    void theZeroOrMorePackagesPrefixFollowsThePitDialect() {
        // spec: P3.5#I3 — **. is PIT's own zero-or-more-packages marker: it reaches the class
        // lane (run, com.example.run) and not the Class#method address lane (which ends #run).
        GlobExclusions exclusions = GlobExclusions.of(List.of("**.run"));
        assertEquals("**.run", exclusions.match("run", "whatever"));
        assertEquals("**.run", exclusions.match("com.example.run", "whatever"));
        assertNull(exclusions.match("com.example.Foo", "run"),
                "the address lane ends #run — **.run does not reach it");
    }

    @Test
    void aRawRegexPatternIsTheDialectsOwnEscapeHatch() {
        // spec: P3.5#I3 — a leading ~ switches the pattern to a raw regex, still full-match: it
        // is part of PIT's Glob vocabulary, not a second dialect Bradley invented.
        assertEquals("~com\\.example\\.Foo.*",
                GlobExclusions.of(List.of("~com\\.example\\.Foo.*"))
                        .match("com.example.Foo", "run"));
        assertNull(GlobExclusions.of(List.of("~com\\.example\\.Bar.*"))
                .match("com.example.Foo", "run"));
    }

    @Test
    void aBlankPatternFailsNamingItsPosition() {
        // spec: P3.5#I4, P3.5 failure behaviour — a blank entry is the silent failure this
        // surface exists to end: it fails loudly naming the 1-based position, never skipped.
        IllegalArgumentException blank = assertThrows(IllegalArgumentException.class,
                () -> GlobExclusions.of(List.of("com.example.*", "  ")));
        assertTrue(blank.getMessage().contains("position 2"), blank.getMessage());
        IllegalArgumentException only = assertThrows(IllegalArgumentException.class,
                () -> GlobExclusions.of(List.of("")));
        assertTrue(only.getMessage().contains("position 1"), only.getMessage());
    }

    @Test
    void anUncompilablePatternFailsNamingThePattern() {
        // spec: P3.5#O7, P3.5#I4 — a raw-regex pattern the dialect cannot compile fails loudly
        // naming the pattern, never silently dropped.
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> GlobExclusions.of(List.of("~(")));
        assertTrue(error.getMessage().contains("~("), error.getMessage());
        assertTrue(error.getMessage().contains("position 1"), error.getMessage());
    }

    @Test
    void theConfiguredOrderIsCarriedVerbatimAndTheEmptySetIsEmpty() {
        // spec: P3.5 Surface — patterns() carries the configured order immutable; none() is the
        // empty set that matches nothing.
        GlobExclusions exclusions = GlobExclusions.of(List.of("b.*", "a.*"));
        assertEquals(List.of("b.*", "a.*"), exclusions.patterns());
        assertTrue(!exclusions.isEmpty());
        assertTrue(GlobExclusions.none().isEmpty());
        assertNull(GlobExclusions.none().match("com.example.Foo", "run"));
        assertThrows(UnsupportedOperationException.class,
                () -> exclusions.patterns().add("c.*"));
    }
}
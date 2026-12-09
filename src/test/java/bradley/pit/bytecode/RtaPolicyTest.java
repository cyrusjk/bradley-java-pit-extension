/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link RtaPolicy}: the glob syntax over dotted class names and the closed-world flag.
 */
class RtaPolicyTest {

    @Test
    void exactClassNameMatchesOnlyItself() {
        // spec: P6.2#O15 — a no-wildcard glob is an exact class name.
        RtaPolicy policy = RtaPolicy.of(List.of("com.foo.api.Service"));

        assertTrue(policy.isRtaSafe("com.foo.api.Service"), "the exact name matches");
        assertFalse(policy.isRtaSafe("com.foo.api.Other"), "a different class does not");
        assertFalse(policy.isRtaSafe("com.foo.api.ServiceImpl"), "a longer name does not");
    }

    @Test
    void starMatchesAnyCharactersIncludingDots() {
        // spec: P6.2#O15 — `*` matches any characters including `.`.
        RtaPolicy policy = RtaPolicy.of(List.of("com.foo.api.*"));

        assertTrue(policy.isRtaSafe("com.foo.api.Service"), "matches the immediate package");
        assertTrue(policy.isRtaSafe("com.foo.api.sub.Deep"), "`*` crosses package boundaries");
        assertFalse(policy.isRtaSafe("com.foo.other.Service"), "a different package does not");
    }

    @Test
    void starMatchesSuffixes() {
        // spec: P6.2#O15 — `*` matches a suffix.
        RtaPolicy policy = RtaPolicy.of(List.of("*Service"));

        assertTrue(policy.isRtaSafe("com.foo.PaymentService"), "suffix wildcard matches");
        assertTrue(policy.isRtaSafe("PaymentService"), "matches even the bare name");
        assertFalse(policy.isRtaSafe("com.foo.PaymentRepository"), "a non-matching suffix does not");
    }

    @Test
    void questionMarkMatchesOneCharacter() {
        // spec: P6.2#O15 — `?` matches exactly one character.
        RtaPolicy policy = RtaPolicy.of(List.of("com.foo.api.Service?"));

        assertTrue(policy.isRtaSafe("com.foo.api.ServiceA"), "? matches one character");
        assertFalse(policy.isRtaSafe("com.foo.api.ServiceAB"), "? does not match two characters");
    }

    @Test
    void regexSpecialCharactersAreMatchedLiterally() {
        // spec: P6.2#O15 — a glob character that is regex-significant (`$` in an inner-class name,
        // `.` in a package) must be escaped to a literal, or the raw name is handed to the regex
        // engine and matches the wrong set. `com.foo.Outer$Inner` matches only the inner class.
        RtaPolicy policy = RtaPolicy.of(List.of("com.foo.Outer$Inner"));

        assertTrue(policy.isRtaSafe("com.foo.Outer$Inner"), "the literal inner-class name matches");
        assertFalse(policy.isRtaSafe("com.foo.Outer"), "the `$` is a literal, not a regex anchor");
    }

    @Test
    void closedWorldMatchesEverything() {
        // spec: P6.2#I8 — the closed-world flag makes every type RTA-safe.
        RtaPolicy policy = RtaPolicy.closedWorld();

        assertTrue(policy.isRtaSafe("com.anything.AtAll"), "closed-world makes every type RTA-safe");
    }

    @Test
    void chaDefaultMatchesNothing() {
        // spec: P6.2#I8 — CHA is the default, so nothing is RTA-safe unless declared.
        RtaPolicy policy = RtaPolicy.cha();

        assertFalse(policy.isRtaSafe("com.foo.api.Service"), "CHA default makes nothing RTA-safe");
    }
}

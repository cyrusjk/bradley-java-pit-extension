/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Blind tests for {@link CommutativeMethods}, the SWAP_PARAMS skip list. The user-defined entries
 * under test are declared in {@code src/test/resources/META-INF/bradley/commutative.txt}, which is
 * on the test classpath alongside the comment-only shipped copy, so the merge path is exercised.
 */
class CommutativeMethodsTest {

    @Test
    void builtInJdkMethodsAreCommutative() {
        // spec: P2.2#O2 — the well-known commutative JDK methods are skipped with no user config
        assertTrue(CommutativeMethods.isCommutative("java/lang/Math", "max", "(II)I"));
        assertTrue(CommutativeMethods.isCommutative("java/lang/Math", "min", "(II)I"));
        assertTrue(CommutativeMethods.isCommutative("java/util/Objects", "equals",
                "(Ljava/lang/Object;Ljava/lang/Object;)Z"));
    }

    @Test
    void aUserListedMethodIsCommutative() {
        // spec: P2.2#O2 — a method the user lists in the classpath resource is skipped too
        assertTrue(CommutativeMethods.isCommutative("com/example/commutative", "symmetric", "(II)I"));
    }

    @Test
    void aDifferentOverloadOfAListedMethodIsNotSkipped() {
        // spec: P2.2#O2 — the commutative key includes the descriptor, so listing one overload does
        // not skip a same-named overload with a different signature.
        assertTrue(CommutativeMethods.isCommutative("com/example/commutative", "symmetric", "(II)I"));
        assertFalse(CommutativeMethods.isCommutative("com/example/commutative", "symmetric", "(JJ)J"));
    }

    @Test
    void anUnlistedMethodIsNotCommutative() {
        // spec: P2.2#O2 — a same-typed call not in the list is still mutated
        assertFalse(CommutativeMethods.isCommutative("com/example/commutative", "other", "(II)I"));
        assertFalse(CommutativeMethods.isCommutative("java/lang/Math", "abs", "(I)I"));
        assertFalse(CommutativeMethods.isCommutative(
                "org/apache/commons/lang3/math/Fraction", "greatestCommonDivisor", "(II)I"));
    }
}

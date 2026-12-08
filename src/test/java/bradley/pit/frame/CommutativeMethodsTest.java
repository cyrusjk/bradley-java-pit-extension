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
        assertTrue(CommutativeMethods.isCommutative("java/lang/Math", "max"));
        assertTrue(CommutativeMethods.isCommutative("java/lang/Math", "min"));
        assertTrue(CommutativeMethods.isCommutative("java/util/Objects", "equals"));
    }

    @Test
    void aUserListedMethodIsCommutative() {
        // spec: P2.2#O2 — a method the user lists in the classpath resource is skipped too
        assertTrue(CommutativeMethods.isCommutative("com/example/commutative", "symmetric"));
    }

    @Test
    void anUnlistedMethodIsNotCommutative() {
        // spec: P2.2#O2 — a same-typed call not in the list is still mutated
        assertFalse(CommutativeMethods.isCommutative("com/example/commutative", "other"));
        assertFalse(CommutativeMethods.isCommutative("java/lang/Math", "abs"));
        assertFalse(CommutativeMethods.isCommutative(
                "org/apache/commons/lang3/math/Fraction", "greatestCommonDivisor"));
    }
}

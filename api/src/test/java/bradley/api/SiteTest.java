/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class SiteTest {

    // oracle: DESIGN.md §4 C3 — mutant identity is (class, method, source line, operator, ordinal),
    // so a site must preserve each component verbatim rather than derive one from another.
    @Test
    void keepsComponentsVerbatim() {
        final Site site = new Site("a/B", "m", "(Ljava/util/List;)V", 3, 42);
        assertEquals("a/B", site.owner());
        assertEquals("m", site.method());
        assertEquals("(Ljava/util/List;)V", site.descriptor());
        assertEquals(3, site.instructionIndex());
        assertEquals(42, site.sourceLine());
    }

    // oracle: DESIGN.md §4 C3 — line 0 is the documented encoding for "no line of its own",
    // so it must be accepted; a negative line is not a value, it is a bug at the call site.
    @Test
    void acceptsZeroButNotNegativeLine() {
        assertEquals(0, new Site("a/B", "m", "()V", 0, 0).sourceLine());
        assertThrows(IllegalArgumentException.class, () -> new Site("a/B", "m", "()V", 0, -1));
    }

    // oracle: DESIGN.md §2 — an address must round-trip for baselines to compare across runs;
    // equal components must therefore produce equal values and equal hashes.
    @Test
    void equalComponentsAreEqualSites() {
        final Site one = new Site("a/B", "m", "()V", 1, 7);
        final Site two = new Site("a/B", "m", "()V", 1, 7);
        assertEquals(one, two);
        assertEquals(one.hashCode(), two.hashCode());
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/** Counts predicate constructions. Public and separate so a child-loaded mutant shares one counter. */
public final class BuildCounter {

    public static int builds;

    private BuildCounter() {
    }
}

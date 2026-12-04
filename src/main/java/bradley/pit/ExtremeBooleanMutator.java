/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/** Extreme mutation of a {@code boolean}/{@code Boolean} method: the body returns {@code false}. */
public final class ExtremeBooleanMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_BOOLEAN";

    public ExtremeBooleanMutator() {
        super(ID);
    }
}

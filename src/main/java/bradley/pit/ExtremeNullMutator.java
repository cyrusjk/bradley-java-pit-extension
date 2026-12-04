/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/** Extreme mutation of every other reference-typed method: the body returns {@code null}. */
public final class ExtremeNullMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_NULL";

    public ExtremeNullMutator() {
        super(ID);
    }
}

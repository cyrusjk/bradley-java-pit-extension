/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/** Extreme mutation of a numeric method (primitive or boxed): the body returns the type's zero. */
public final class ExtremeZeroMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_ZERO";

    public ExtremeZeroMutator() {
        super(ID);
    }
}

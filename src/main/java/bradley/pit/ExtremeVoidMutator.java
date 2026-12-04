/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/** Extreme mutation of a {@code void} method: the body is removed, nothing is returned. */
public final class ExtremeVoidMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_VOID";

    public ExtremeVoidMutator() {
        super(ID);
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/**
 * Extreme mutation of a method whose return type's empty instance is the convention ({@code String},
 * collections, {@code Optional}, {@code Stream}): the body returns that empty instance, not null.
 */
public final class ExtremeEmptyMutator extends ExtremeMutatorFactory {

    public static final String ID = "bradley.EXTREME_EMPTY";

    public ExtremeEmptyMutator() {
        super(ID);
    }
}

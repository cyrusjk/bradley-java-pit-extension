/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

/** A current-time call returns the epoch boundary (1970-01-01T00:00:00Z), type-correct per call. */
public final class ClockEpochMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CLOCK_EPOCH";

    public ClockEpochMutator() {
        super(ID, "replaced the current time with the epoch");
    }
}

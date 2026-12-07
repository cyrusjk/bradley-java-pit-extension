/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One status transition for one mutant: its status changed from {@code from} to {@code to}, or
 * (both {@link MutantStatus#KILLED}) its killing test changed. {@code killingTest} is the current
 * test, and is absent when {@code to} is not {@link MutantStatus#KILLED}.
 */
public final class Transition {

    private final MutantStatus from;
    private final MutantStatus to;
    private final MutantRef mutant;
    private final @Nullable String killingTest;

    private Transition(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest) {
        this.from = from;
        this.to = to;
        this.mutant = mutant;
        this.killingTest = killingTest;
    }

    public static Transition of(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest) {
        return new Transition(from, to, mutant, killingTest);
    }

    public MutantStatus from() {
        return from;
    }

    public MutantStatus to() {
        return to;
    }

    public MutantRef mutant() {
        return mutant;
    }

    public @Nullable String killingTest() {
        return killingTest;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Transition)) {
            return false;
        }
        Transition that = (Transition) other;
        return from == that.from
                && to == that.to
                && mutant.equals(that.mutant)
                && Objects.equals(killingTest, that.killingTest);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to, mutant, killingTest);
    }

    @Override
    public String toString() {
        return from + " -> " + to + " " + mutant;
    }
}

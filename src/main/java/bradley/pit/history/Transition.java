/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.annotations.StakeLevel;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One status transition for one mutant: its status changed from {@code from} to {@code to}, its
 * level changed (so {@code from} may equal {@code to}), its acknowledged state changed, or (both
 * {@link MutantStatus#KILLED}) its killing test changed. {@code killingTest} is the current test,
 * and is absent when {@code to} is not {@link MutantStatus#KILLED}. {@code level} is the
 * significance level of the {@code to} state (contract P7.1) and {@code acknowledged} whether an
 * in-scope {@code @Survivable} covers it (contract P7.2); both are persisted so a reconstructed
 * snapshot excludes IGNORABLE and acknowledged results from its score exactly as the live run did.
 */
public final class Transition {

    private final MutantStatus from;
    private final MutantStatus to;
    private final MutantRef mutant;
    private final @Nullable String killingTest;
    private final StakeLevel level;
    private final boolean acknowledged;

    private Transition(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest,
            StakeLevel level, boolean acknowledged) {
        this.from = from;
        this.to = to;
        this.mutant = mutant;
        this.killingTest = killingTest;
        this.level = Objects.requireNonNull(level, "level");
        this.acknowledged = acknowledged;
    }

    public static Transition of(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest) {
        return new Transition(from, to, mutant, killingTest, StakeLevel.NORMAL, false);
    }

    public static Transition of(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest,
            StakeLevel level) {
        return new Transition(from, to, mutant, killingTest, level, false);
    }

    public static Transition of(
            MutantStatus from, MutantStatus to, MutantRef mutant, @Nullable String killingTest,
            StakeLevel level, boolean acknowledged) {
        return new Transition(from, to, mutant, killingTest, level, acknowledged);
    }

    public MutantStatus from() {
        return from;
    }

    public MutantStatus to() {
        return to;
    }

    public MutantRef getMutant() {
        return mutant;
    }

    public @Nullable String killingTest() {
        return killingTest;
    }

    public StakeLevel getLevel() {
        return level;
    }

    public boolean getAcknowledged() {
        return acknowledged;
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
                && level == that.level
                && acknowledged == that.acknowledged
                && mutant.equals(that.mutant)
                && Objects.equals(killingTest, that.killingTest);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to, mutant, killingTest, level, acknowledged);
    }

    @Override
    public String toString() {
        return from + " -> " + to + " " + mutant;
    }
}

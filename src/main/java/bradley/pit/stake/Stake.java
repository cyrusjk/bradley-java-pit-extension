/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import java.util.Objects;
import java.util.Set;

/**
 * A test's effective stake (contract P7.1): the significance level, the operators it is scoped to
 * (an empty set means every operator — the omitted form; an explicitly empty annotation array never
 * reaches this layer: the reader discards it as absent and warns), and the contextual text. A
 * {@link #normal()} stake is the default a test contributes when it carries no {@code @Stake}
 * annotation.
 */
public final class Stake {

    private final StakeLevel level;
    private final Set<String> mutators;
    private final String text;

    private Stake(StakeLevel level, Set<String> mutators, String text) {
        this.level = Objects.requireNonNull(level, "level");
        this.mutators = Set.copyOf(Objects.requireNonNull(mutators, "mutators"));
        this.text = Objects.requireNonNull(text, "text");
    }

    public static Stake of(StakeLevel level, Set<String> mutators, String text) {
        return new Stake(level, mutators, text);
    }

    /** The default stake an unannotated test contributes. */
    public static Stake normal() {
        return new Stake(StakeLevel.NORMAL, Set.of(), "");
    }

    public StakeLevel getLevel() {
        return level;
    }

    public Set<String> getMutators() {
        return mutators;
    }

    public String getText() {
        return text;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Stake)) {
            return false;
        }
        Stake that = (Stake) other;
        return level == that.level && mutators.equals(that.mutators) && text.equals(that.text);
    }

    @Override
    public int hashCode() {
        return Objects.hash(level, mutators, text);
    }

    @Override
    public String toString() {
        return level + (mutators.isEmpty() ? "" : " for " + mutators)
                + (text.isEmpty() ? "" : " (" + text + ")");
    }
}

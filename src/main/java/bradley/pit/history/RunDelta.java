/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantKey;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The outcome of comparing two runs: a delta (transitions + newly-introduced mutants + removed
 * mutants), or a re-baseline (everything is new) when the config changed. A re-baseline carries a
 * descriptive {@code reason} naming what changed; a delta's reason is null.
 */
public final class RunDelta {

    private final boolean rebaseline;
    private final @Nullable String reason;
    private final List<Transition> transitions;
    private final List<IntroducedMutant> newMutants;
    private final List<MutantKey> removed;

    private RunDelta(
            boolean rebaseline, @Nullable String reason, List<Transition> transitions,
            List<IntroducedMutant> newMutants, List<MutantKey> removed) {
        this.rebaseline = rebaseline;
        this.reason = reason;
        this.transitions = List.copyOf(transitions);
        this.newMutants = List.copyOf(newMutants);
        this.removed = List.copyOf(removed);
    }

    public static RunDelta delta(
            List<Transition> transitions, List<IntroducedMutant> newMutants, List<MutantKey> removed) {
        return new RunDelta(false, null, transitions, newMutants, removed);
    }

    public static RunDelta rebaseline(String reason, List<IntroducedMutant> allMutants) {
        return new RunDelta(true, reason, List.of(), allMutants, List.of());
    }

    public boolean isRebaseline() {
        return rebaseline;
    }

    public @Nullable String reason() {
        return reason;
    }

    public List<Transition> transitions() {
        return transitions;
    }

    public List<IntroducedMutant> newMutants() {
        return newMutants;
    }

    /** Mutants present in the previous run and absent now; their keys, for removal on replay. */
    public List<MutantKey> removed() {
        return removed;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RunDelta)) {
            return false;
        }
        RunDelta that = (RunDelta) other;
        return rebaseline == that.rebaseline
                && Objects.equals(reason, that.reason)
                && transitions.equals(that.transitions)
                && newMutants.equals(that.newMutants)
                && removed.equals(that.removed);
    }

    @Override
    public int hashCode() {
        return Objects.hash(rebaseline, reason, transitions, newMutants, removed);
    }

    @Override
    public String toString() {
        return rebaseline ? "rebaseline (" + reason + ")" : "delta " + transitions;
    }
}

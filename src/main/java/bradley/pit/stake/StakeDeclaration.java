/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import java.util.Objects;
import java.util.Set;

/**
 * One {@code @Stake} occurrence's declared fact (contract P7.1): the level, the operators it is
 * scoped to, whether the {@code mutators} member was written at all, and the text. Unlike
 * {@link Stake} — the effective value where an empty set means every operator — this preserves the
 * omitted-vs-explicitly-empty distinction the resolver needs to apply the ruled convention.
 */
public final class StakeDeclaration {

    private final StakeLevel level;
    private final boolean mutatorsSeen;
    private final Set<String> mutators;
    private final String text;

    public StakeDeclaration(
            StakeLevel level, boolean mutatorsSeen, Set<String> mutators, String text) {
        this.level = Objects.requireNonNull(level, "level");
        this.mutatorsSeen = mutatorsSeen;
        this.mutators = Set.copyOf(Objects.requireNonNull(mutators, "mutators"));
        this.text = Objects.requireNonNull(text, "text");
    }

    public StakeLevel getLevel() {
        return level;
    }

    public boolean getMutatorsSeen() {
        return mutatorsSeen;
    }

    public Set<String> getMutators() {
        return mutators;
    }

    public String getText() {
        return text;
    }

    /** The ruled convention (2026-12-11): an explicitly empty array applies to no operator — inert. */
    public boolean getExplicitlyEmpty() {
        return mutatorsSeen && mutators.isEmpty();
    }
}

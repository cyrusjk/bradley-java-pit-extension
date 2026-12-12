/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import java.util.Objects;
import java.util.Set;

/**
 * One {@code @Survivable} occurrence's declared fact (contract P7.2): the acknowledged operators
 * and whether the {@code mutators} member was written. Omitted is the blanket form; explicitly
 * empty is inert (the resolver warns and treats it as absent).
 */
public final class SurvivableDeclaration {

    private final boolean mutatorsSeen;
    private final Set<String> mutators;

    public SurvivableDeclaration(boolean mutatorsSeen, Set<String> mutators) {
        this.mutatorsSeen = mutatorsSeen;
        this.mutators = Set.copyOf(Objects.requireNonNull(mutators, "mutators"));
    }

    public boolean getMutatorsSeen() {
        return mutatorsSeen;
    }

    public Set<String> getMutators() {
        return mutators;
    }

    /** The ruled convention (2026-12-11): an explicitly empty array applies to no operator — inert. */
    public boolean getExplicitlyEmpty() {
        return mutatorsSeen && mutators.isEmpty();
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import java.util.Objects;
import java.util.Set;

/**
 * One {@code @Survivable} occurrence's declared fact (contracts P7.2, P8.1): the acknowledged
 * operators, whether the {@code mutators} member was written, the author's {@code text}, and — once
 * resolved for a test element — the declaring element it is attributed to and the {@code @Domain}
 * labels that element carries. Omitted {@code mutators} is the blanket form; explicitly empty is
 * inert (the resolver warns and treats it as absent).
 */
public final class SurvivableDeclaration {

    private final boolean mutatorsSeen;
    private final Set<String> mutators;
    private final String text;
    private final String element;
    private final Set<String> domains;

    public SurvivableDeclaration(boolean mutatorsSeen, Set<String> mutators) {
        this(mutatorsSeen, mutators, "", "", Set.of());
    }

    public SurvivableDeclaration(boolean mutatorsSeen, Set<String> mutators, String text) {
        this(mutatorsSeen, mutators, text, "", Set.of());
    }

    private SurvivableDeclaration(
            boolean mutatorsSeen, Set<String> mutators, String text, String element,
            Set<String> domains) {
        this.mutatorsSeen = mutatorsSeen;
        this.mutators = Set.copyOf(Objects.requireNonNull(mutators, "mutators"));
        this.text = Objects.requireNonNull(text, "text");
        this.element = Objects.requireNonNull(element, "element");
        this.domains = Set.copyOf(Objects.requireNonNull(domains, "domains"));
    }

    public boolean getMutatorsSeen() {
        return mutatorsSeen;
    }

    public Set<String> getMutators() {
        return mutators;
    }

    /** The author's contextual note, or {@code ""} when the annotation carries none. */
    public String getText() {
        return text;
    }

    /** The declaring test element ({@code ClassName} or {@code ClassName#method}); empty when unresolved. */
    public String getElement() {
        return element;
    }

    /** The {@code @Domain} labels the declaring element carries; empty when none. */
    public Set<String> getDomains() {
        return domains;
    }

    /** A copy of this declaration attributed to its declaring element and that element's domains. */
    public SurvivableDeclaration attributedTo(String element, Set<String> domains) {
        return new SurvivableDeclaration(mutatorsSeen, mutators, text, element, domains);
    }

    /** The ruled convention (2026-12-11): an explicitly empty array applies to no operator — inert. */
    public boolean getExplicitlyEmpty() {
        return mutatorsSeen && mutators.isEmpty();
    }
}

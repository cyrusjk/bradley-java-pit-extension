/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import java.util.Objects;
import java.util.Set;

/**
 * One {@code @Domain} occurrence's declared fact (contract P7.3): the capability name. A domain is
 * an open string — Bradley does not enumerate or validate names against a registry. An empty name
 * is inert (the resolver warns and treats it as absent).
 */
public final class DomainDeclaration {

    private final String name;

    public DomainDeclaration(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }

    public String getName() {
        return name;
    }

    /** The ruled convention (P7.3 Failure behaviour): an empty name is inert. */
    public boolean empty() {
        return name.isEmpty();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DomainDeclaration)) {
            return false;
        }
        return name.equals(((DomainDeclaration) other).name);
    }

    @Override
    public int hashCode() {
        return name.hashCode();
    }

    @Override
    public String toString() {
        return "@Domain(\"" + name + "\")";
    }

    /** A set of domain names, the grouping fact carried on a result's disposition. */
    public static Set<String> namesOf(Iterable<DomainDeclaration> declarations) {
        Set<String> names = new java.util.LinkedHashSet<>();
        for (DomainDeclaration declaration : declarations) {
            if (!declaration.empty()) {
                names.add(declaration.getName());
            }
        }
        return names;
    }
}
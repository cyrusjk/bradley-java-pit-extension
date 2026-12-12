/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import java.util.Objects;
import java.util.Set;

/**
 * The {@code @Domain} effect for one mutant result (contract P7.3): the union of the owning tests'
 * effective domain sets. Its presence in the {@link bradley.pit.annotation.Disposition} is the
 * grouping fact; the conclusions it drives (per-domain grouping, the per-domain fail threshold) are
 * derived by consumers, never stored as a verdict.
 */
public final class DomainEffect {

    private final Set<String> domains;

    public DomainEffect(Set<String> domains) {
        this.domains = Set.copyOf(Objects.requireNonNull(domains, "domains"));
    }

    public Set<String> getDomains() {
        return domains;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DomainEffect)) {
            return false;
        }
        return domains.equals(((DomainEffect) other).domains);
    }

    @Override
    public int hashCode() {
        return domains.hashCode();
    }

    @Override
    public String toString() {
        return "DomainEffect" + domains;
    }
}
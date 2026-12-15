/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import bradley.annotations.MutateScope;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The operator policy one mutant inherits from its covering tests' {@code @Mutate} declarations
 * (contract P7.4). Declarations combine by union, independent of order: when any covering test
 * narrows, the allowed set is the union of the valid narrow lists plus the union of the widen
 * lists; otherwise the allowed set is the run's default set plus the union of the widen lists. A
 * declaration whose operator names all resolve to nothing (unknown or explicitly empty) is inert
 * and never narrows the default to the empty set.
 */
public final class MutatePolicy {

    /** Resolves an operator id to the globally unique ids of the registered mutator factories. */
    @FunctionalInterface
    public interface OperatorResolver {
        Set<String> guidsOf(String operatorName);
    }

    private final boolean narrowed;
    private final Set<String> narrowNames;
    private final Set<String> widenNames;
    private final Set<String> narrowGuids;
    private final Set<String> widenGuids;
    private final Set<String> unknownNames;

    private MutatePolicy(
            boolean narrowed,
            Set<String> narrowNames,
            Set<String> widenNames,
            Set<String> narrowGuids,
            Set<String> widenGuids,
            Set<String> unknownNames) {
        this.narrowed = narrowed;
        this.narrowNames = Set.copyOf(narrowNames);
        this.widenNames = Set.copyOf(widenNames);
        this.narrowGuids = Set.copyOf(narrowGuids);
        this.widenGuids = Set.copyOf(widenGuids);
        this.unknownNames = Set.copyOf(unknownNames);
    }

    /**
     * Combines the effective declarations of a mutant's covering tests. Inert (explicitly empty)
     * declarations are ignored; a name the resolver maps to no factory is recorded as unknown and
     * contributes nothing.
     */
    public static MutatePolicy of(
            List<MutateDeclaration> declarations, OperatorResolver resolver) {
        Map<String, Set<String>> guidsByName = new LinkedHashMap<>();
        Set<String> unknown = new LinkedHashSet<>();
        Set<String> narrowNames = new LinkedHashSet<>();
        Set<String> widenNames = new LinkedHashSet<>();
        Set<String> narrowGuids = new LinkedHashSet<>();
        Set<String> widenGuids = new LinkedHashSet<>();
        boolean narrowed = false;
        for (MutateDeclaration declaration : declarations) {
            if (null == declaration || declaration.isInert()) {
                continue;
            }
            Set<String> validNames = new LinkedHashSet<>();
            Set<String> guids = new LinkedHashSet<>();
            for (String name : declaration.getOperators()) {
                Set<String> resolved = guidsByName.computeIfAbsent(name, resolver::guidsOf);
                if (resolved.isEmpty()) {
                    unknown.add(name);
                } else {
                    validNames.add(name);
                    guids.addAll(resolved);
                }
            }
            if (validNames.isEmpty()) {
                // Every name was unknown: inert, never a narrowing to nothing (Invariant 6).
                continue;
            }
            if (declaration.getScope() == MutateScope.WIDEN) {
                widenNames.addAll(validNames);
                widenGuids.addAll(guids);
            } else {
                narrowed = true;
                narrowNames.addAll(validNames);
                narrowGuids.addAll(guids);
            }
        }
        return new MutatePolicy(
                narrowed, narrowNames, widenNames, narrowGuids, widenGuids, unknown);
    }

    public boolean isNarrowed() {
        return narrowed;
    }

    public Set<String> getNarrowNames() {
        return narrowNames;
    }

    public Set<String> getWidenNames() {
        return widenNames;
    }

    public Set<String> getNarrowGuids() {
        return narrowGuids;
    }

    public Set<String> getWidenGuids() {
        return widenGuids;
    }

    /** Operator names that named no registered operator. */
    public Set<String> getUnknownNames() {
        return unknownNames;
    }

    /** Whether a mutant of {@code operatorGuid} is allowed under this policy. */
    public boolean allows(String operatorGuid, Set<String> defaultGuids) {
        if (narrowed) {
            if (narrowGuids.contains(operatorGuid)) {
                return true;
            }
        } else if (defaultGuids.contains(operatorGuid)) {
            return true;
        }
        return widenGuids.contains(operatorGuid);
    }
}

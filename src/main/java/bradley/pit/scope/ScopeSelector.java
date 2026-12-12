/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import java.util.function.Predicate;

/**
 * A change-scope selector: a primitive or a composition (union, intersection, difference,
 * complement). Each selector is a predicate over a mutant's facts; the three presets expand to
 * compositions of primitives and hold no hidden clause beyond their written expansion.
 */
public final class ScopeSelector {

    private final Predicate<MutantFacts> predicate;

    private ScopeSelector(Predicate<MutantFacts> predicate) {
        this.predicate = predicate;
    }

    public static ScopeSelector changedLines() {
        return new ScopeSelector(MutantFacts::getChangedLine);
    }

    public static ScopeSelector changedClasses() {
        return new ScopeSelector(MutantFacts::getChangedClass);
    }

    public static ScopeSelector generated() {
        return new ScopeSelector(MutantFacts::getGenerated);
    }

    public static ScopeSelector newlyCoveredByTests() {
        return new ScopeSelector(MutantFacts::getNewlyCovered);
    }

    public static ScopeSelector baselineStatus() {
        return new ScopeSelector(MutantFacts::hasBaselineStatus);
    }

    /** {@code changedLines ∪ changedClasses}. */
    public static ScopeSelector changedCode() {
        return changedLines().union(changedClasses());
    }

    /** {@code newlyCoveredByTests ∪ changedLines}. */
    public static ScopeSelector changedTests() {
        return newlyCoveredByTests().union(changedLines());
    }

    /** {@code changedCode ∪ changedTests}. */
    public static ScopeSelector both() {
        return changedCode().union(changedTests());
    }

    public ScopeSelector union(ScopeSelector other) {
        return new ScopeSelector(f -> predicate.test(f) || other.predicate.test(f));
    }

    public ScopeSelector intersect(ScopeSelector other) {
        return new ScopeSelector(f -> predicate.test(f) && other.predicate.test(f));
    }

    public ScopeSelector minus(ScopeSelector other) {
        return new ScopeSelector(f -> predicate.test(f) && !other.predicate.test(f));
    }

    public ScopeSelector not() {
        return new ScopeSelector(f -> !predicate.test(f));
    }

    public ScopeVerdict evaluate(MutantFacts facts) {
        return predicate.test(facts) ? ScopeVerdict.IN_SCOPE : ScopeVerdict.OUT_OF_SCOPE;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

/**
 * A change-scope selector: a primitive or a composition (union, intersection, difference,
 * complement). The three presets expand to compositions of primitives.
 */
public final class ScopeSelector {

    private ScopeSelector() {}

    public static ScopeSelector changedLines() {
        return new ScopeSelector();
    }

    public static ScopeSelector changedClasses() {
        return new ScopeSelector();
    }

    public static ScopeSelector generated() {
        return new ScopeSelector();
    }

    public static ScopeSelector newlyCoveredByTests() {
        return new ScopeSelector();
    }

    public static ScopeSelector baselineStatus() {
        return new ScopeSelector();
    }

    /** {@code changedLines ∪ changedClasses}. */
    public static ScopeSelector changedCode() {
        return new ScopeSelector();
    }

    /** {@code newlyCoveredByTests ∪ changedLines}. */
    public static ScopeSelector changedTests() {
        return new ScopeSelector();
    }

    /** {@code changedCode ∪ changedTests}. */
    public static ScopeSelector both() {
        return new ScopeSelector();
    }

    public ScopeSelector union(ScopeSelector other) {
        return new ScopeSelector();
    }

    public ScopeSelector intersect(ScopeSelector other) {
        return new ScopeSelector();
    }

    public ScopeSelector minus(ScopeSelector other) {
        return new ScopeSelector();
    }

    public ScopeSelector not() {
        return new ScopeSelector();
    }

    @SuppressWarnings("DoNotCallSuggester")
    public ScopeVerdict evaluate(MutantFacts facts) {
        throw new UnsupportedOperationException("P5.1 S1 skeleton — evaluate() is S5");
    }
}

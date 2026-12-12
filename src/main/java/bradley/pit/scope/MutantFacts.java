/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import java.util.Objects;

/**
 * The per-mutant facts a change-scope selector reads. Each fact is already resolved by the diff and
 * baseline inputs; the selector algebra only composes these booleans.
 */
public final class MutantFacts {

    private final boolean changedLine;
    private final boolean changedClass;
    private final boolean generated;
    private final boolean newlyCovered;
    private final boolean hasBaselineStatus;

    private MutantFacts(
            boolean changedLine,
            boolean changedClass,
            boolean generated,
            boolean newlyCovered,
            boolean hasBaselineStatus) {
        this.changedLine = changedLine;
        this.changedClass = changedClass;
        this.generated = generated;
        this.newlyCovered = newlyCovered;
        this.hasBaselineStatus = hasBaselineStatus;
    }

    public static MutantFacts of(
            boolean changedLine,
            boolean changedClass,
            boolean generated,
            boolean newlyCovered,
            boolean hasBaselineStatus) {
        return new MutantFacts(changedLine, changedClass, generated, newlyCovered, hasBaselineStatus);
    }

    public boolean getChangedLine() {
        return changedLine;
    }

    public boolean getChangedClass() {
        return changedClass;
    }

    public boolean getGenerated() {
        return generated;
    }

    public boolean getNewlyCovered() {
        return newlyCovered;
    }

    public boolean hasBaselineStatus() {
        return hasBaselineStatus;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutantFacts)) {
            return false;
        }
        MutantFacts that = (MutantFacts) other;
        return changedLine == that.changedLine
                && changedClass == that.changedClass
                && generated == that.generated
                && newlyCovered == that.newlyCovered
                && hasBaselineStatus == that.hasBaselineStatus;
    }

    @Override
    public int hashCode() {
        return Objects.hash(changedLine, changedClass, generated, newlyCovered, hasBaselineStatus);
    }

    @Override
    public String toString() {
        return "MutantFacts{changedLine=" + changedLine
                + ", changedClass=" + changedClass
                + ", generated=" + generated
                + ", newlyCovered=" + newlyCovered
                + ", hasBaselineStatus=" + hasBaselineStatus
                + '}';
    }
}

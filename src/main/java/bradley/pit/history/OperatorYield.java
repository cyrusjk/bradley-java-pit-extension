/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;

/**
 * One operator's yield over the recorded runs: how many mutants it produced and how many of those
 * survived. Yield (survived / produced) is the pruning signal; this is the raw count pair it is
 * derived from.
 */
public final class OperatorYield {

    private final int produced;
    private final int survived;

    private OperatorYield(int produced, int survived) {
        this.produced = produced;
        this.survived = survived;
    }

    public static OperatorYield of(int produced, int survived) {
        return new OperatorYield(produced, survived);
    }

    public int getProduced() {
        return produced;
    }

    public int getSurvived() {
        return survived;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof OperatorYield)) {
            return false;
        }
        OperatorYield that = (OperatorYield) other;
        return produced == that.produced && survived == that.survived;
    }

    @Override
    public int hashCode() {
        return Objects.hash(produced, survived);
    }

    @Override
    public String toString() {
        return "yield " + survived + "/" + produced;
    }
}

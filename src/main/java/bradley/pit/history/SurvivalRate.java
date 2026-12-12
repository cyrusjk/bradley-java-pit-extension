/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;

/**
 * Per (class, operator) survival rate — the "nothing tests this role here" matrix cell. The ratio
 * is survived / (killed + survived); when neither is present it is NaN (no scorable mutants).
 */
public final class SurvivalRate {

    private final int killed;
    private final int survived;

    private SurvivalRate(int killed, int survived) {
        this.killed = killed;
        this.survived = survived;
    }

    public static SurvivalRate of(int killed, int survived) {
        return new SurvivalRate(killed, survived);
    }

    public int getKilled() {
        return killed;
    }

    public int getSurvived() {
        return survived;
    }

    public double getRatio() {
        return (double) survived / (killed + survived);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SurvivalRate)) {
            return false;
        }
        SurvivalRate that = (SurvivalRate) other;
        return killed == that.killed && survived == that.survived;
    }

    @Override
    public int hashCode() {
        return Objects.hash(killed, survived);
    }

    @Override
    public String toString() {
        return "killed=" + killed + " survived=" + survived;
    }
}

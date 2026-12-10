/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.annotations.StakeLevel;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A mutant's result in one run: its status, the killing test when killed, and the significance
 * level its owning tests confer (contract P7.1). The level is persisted so a reconstructed
 * {@link RunSnapshot} can exclude {@link StakeLevel#IGNORABLE} findings from the score exactly as
 * the live run does.
 */
public final class MutantResult {

    private final MutantStatus status;
    private final @Nullable String killingTest;
    private final StakeLevel level;

    private MutantResult(MutantStatus status, @Nullable String killingTest, StakeLevel level) {
        this.status = status;
        this.killingTest = killingTest;
        this.level = Objects.requireNonNull(level, "level");
    }

    public static MutantResult of(MutantStatus status, @Nullable String killingTest) {
        return new MutantResult(status, killingTest, StakeLevel.NORMAL);
    }

    public static MutantResult of(MutantStatus status, @Nullable String killingTest, StakeLevel level) {
        return new MutantResult(status, killingTest, level);
    }

    public MutantStatus status() {
        return status;
    }

    public @Nullable String killingTest() {
        return killingTest;
    }

    public StakeLevel level() {
        return level;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutantResult)) {
            return false;
        }
        MutantResult that = (MutantResult) other;
        return status == that.status
                && level == that.level
                && Objects.equals(killingTest, that.killingTest);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, killingTest, level);
    }

    @Override
    public String toString() {
        return status + (killingTest == null ? "" : " by " + killingTest)
                + (level == StakeLevel.NORMAL ? "" : " [" + level + "]");
    }
}

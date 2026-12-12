/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.annotations.StakeLevel;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A mutant's result in one run: its status, the killing test when killed, the significance level its
 * owning tests confer (contract P7.1), and whether an in-scope {@code @Survivable} acknowledged it
 * (contract P7.2). Level and acknowledgement are both facts carried here so a reconstructed
 * {@link RunSnapshot} derives the same conclusions the live run did: IGNORABLE findings and
 * acknowledged results drop out of the score. Conclusions are derived by consumers, never stored as
 * verdicts.
 */
public final class MutantResult {

    private final MutantStatus status;
    private final @Nullable String killingTest;
    private final StakeLevel level;
    private final boolean acknowledged;

    private MutantResult(
            MutantStatus status, @Nullable String killingTest, StakeLevel level,
            boolean acknowledged) {
        this.status = status;
        this.killingTest = killingTest;
        this.level = Objects.requireNonNull(level, "level");
        this.acknowledged = acknowledged;
    }

    public static MutantResult of(MutantStatus status, @Nullable String killingTest) {
        return new MutantResult(status, killingTest, StakeLevel.NORMAL, false);
    }

    public static MutantResult of(
            MutantStatus status, @Nullable String killingTest, StakeLevel level) {
        return new MutantResult(status, killingTest, level, false);
    }

    public static MutantResult of(
            MutantStatus status, @Nullable String killingTest, StakeLevel level,
            boolean acknowledged) {
        return new MutantResult(status, killingTest, level, acknowledged);
    }

    public MutantStatus getStatus() {
        return status;
    }

    public @Nullable String killingTest() {
        return killingTest;
    }

    public StakeLevel getLevel() {
        return level;
    }

    /**
     * Whether an in-scope {@code @Survivable} acknowledged this result. An acknowledged result drops
     * out of the score totals; the conclusion is derived by consumers, not stored as a verdict.
     */
    public boolean getAcknowledged() {
        return acknowledged;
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
                && acknowledged == that.acknowledged
                && Objects.equals(killingTest, that.killingTest);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, killingTest, level, acknowledged);
    }

    @Override
    public String toString() {
        return status + (killingTest == null ? "" : " by " + killingTest)
                + (level == StakeLevel.NORMAL ? "" : " [" + level + "]")
                + (acknowledged ? " [survivable]" : "");
    }
}
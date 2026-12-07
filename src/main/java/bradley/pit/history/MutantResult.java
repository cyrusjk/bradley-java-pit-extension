/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** A mutant's result in one run: its status and, when killed, the killing test. */
public final class MutantResult {

    private final MutantStatus status;
    private final @Nullable String killingTest;

    private MutantResult(MutantStatus status, @Nullable String killingTest) {
        this.status = status;
        this.killingTest = killingTest;
    }

    public static MutantResult of(MutantStatus status, @Nullable String killingTest) {
        return new MutantResult(status, killingTest);
    }

    public MutantStatus status() {
        return status;
    }

    public @Nullable String killingTest() {
        return killingTest;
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
        return status == that.status && Objects.equals(killingTest, that.killingTest);
    }

    @Override
    public int hashCode() {
        return Objects.hash(status, killingTest);
    }

    @Override
    public String toString() {
        return status + (killingTest == null ? "" : " by " + killingTest);
    }
}

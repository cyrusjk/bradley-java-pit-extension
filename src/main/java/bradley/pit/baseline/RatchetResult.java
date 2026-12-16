/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

import bradley.pit.identity.MutantKey;
import java.util.List;
import java.util.Objects;

/** The outcome of the ratchet gate: whether it passes and which mutants regressed. */
public final class RatchetResult {

    private final boolean passed;
    private final List<MutantKey> regressions;

    private RatchetResult(boolean passed, List<MutantKey> regressions) {
        this.passed = passed;
        this.regressions = List.copyOf(regressions);
    }

    /**
     * Creates a ratchet outcome.
     *
     * @param passed whether no regression was found
     * @param regressions the keys that regressed
     * @return the outcome
     */
    public static RatchetResult of(boolean passed, List<MutantKey> regressions) {
        return new RatchetResult(passed, regressions);
    }

    /**
     * Whether the ratchet passes (no regression).
     *
     * @return whether it passed
     */
    public boolean getPassed() {
        return passed;
    }

    /**
     * The keys that regressed (KILLED in the baseline, not KILLED now).
     *
     * @return the regressed keys
     */
    public List<MutantKey> getRegressions() {
        return regressions;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RatchetResult)) {
            return false;
        }
        RatchetResult that = (RatchetResult) other;
        return passed == that.passed && regressions.equals(that.regressions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(passed, regressions);
    }

    @Override
    public String toString() {
        return "RatchetResult{passed=" + passed + ", regressions=" + regressions + '}';
    }
}

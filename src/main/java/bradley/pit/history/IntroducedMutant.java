/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;

/**
 * A mutant introduced in a run: its ref (key + address) and its result (status + killing test) at
 * introduction. A new mutant is not a transition (it has no "from"), but its initial status must be
 * persisted or a loader cannot reconstruct the run's full state.
 */
public final class IntroducedMutant {

    private final MutantRef ref;
    private final MutantResult result;

    private IntroducedMutant(MutantRef ref, MutantResult result) {
        this.ref = ref;
        this.result = result;
    }

    public static IntroducedMutant of(MutantRef ref, MutantResult result) {
        return new IntroducedMutant(ref, result);
    }

    public MutantRef getRef() {
        return ref;
    }

    public MutantResult getResult() {
        return result;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof IntroducedMutant)) {
            return false;
        }
        IntroducedMutant that = (IntroducedMutant) other;
        return ref.equals(that.ref) && result.equals(that.result);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ref, result);
    }

    @Override
    public String toString() {
        return ref + " " + result;
    }
}

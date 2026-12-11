/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.util.Objects;

/**
 * A mutant removed in a run: its ref (key + address) plus its last result (status + killing test +
 * level) at removal. A removed mutant is not a transition (it has no "to"), but its final state must
 * be persisted or a loader cannot reconstruct what was lost, and a reader cannot tell what the
 * removed mutant last did.
 */
public final class RemovedMutant {

    private final MutantRef ref;
    private final MutantResult result;

    private RemovedMutant(MutantRef ref, MutantResult result) {
        this.ref = ref;
        this.result = result;
    }

    public static RemovedMutant of(MutantRef ref, MutantResult result) {
        return new RemovedMutant(ref, result);
    }

    public MutantRef ref() {
        return ref;
    }

    public MutantResult result() {
        return result;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RemovedMutant)) {
            return false;
        }
        RemovedMutant that = (RemovedMutant) other;
        return ref.equals(that.ref) && result.equals(that.result);
    }

    @Override
    public int hashCode() {
        return Objects.hash(ref, result);
    }

    @Override
    public String toString() {
        return ref + " removed " + result;
    }
}

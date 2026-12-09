/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.identity.MutantKey;

/**
 * Deterministic verification sampling (P6.5): decides whether a would-be-reused mutant is re-run to
 * check the reuse assumption, as a pure function of its key and the rate. No RNG, so a run is
 * reproducible (Invariant 2). A rate of 0 samples nothing, 1 samples everything.
 */
final class VerificationSampler {

    private VerificationSampler() {}

    static boolean sample(MutantKey key, double rate) {
        if (rate <= 0.0) {
            return false;
        }
        if (rate >= 1.0) {
            return true;
        }
        // Fold the key tuple into a stable byte. String.hashCode is specified (stable across JVMs and
        // versions), so the decision is reproducible; NUL separators keep the tuple unambiguous.
        String folded = key.methodContentHash() + '\u0000' + key.operatorId() + '\u0000'
                + key.deltaSignature();
        int low = folded.hashCode() & 0xFF;
        return low < (int) Math.round(rate * 256.0);
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.identity.MutantKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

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
        // Fold the key tuple and hash it with SHA-256. String.hashCode is linear in its characters, so
        // sibling mutants (keys sharing the long method-content-hash prefix and differing only in the
        // trailing index) cluster into near-consecutive low bytes, deterministically excluding whole
        // method groups. SHA-256's avalanche decorrelates them (a uniform sample); it is a fixed
        // algorithm, so the decision stays reproducible across JVMs (Invariant 2).
        String folded = key.getMethodContentHash() + '\u0000' + key.getOperatorId() + '\u0000'
                + key.getDeltaSignature();
        int low = sha256(folded)[0] & 0xFF;
        return low < (int) Math.round(rate * 256.0);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}

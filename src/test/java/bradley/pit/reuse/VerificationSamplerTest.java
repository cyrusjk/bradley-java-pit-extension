/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.MutantKey;
import org.junit.jupiter.api.Test;

/**
 * Acceptance tests for the P6.5 verification sampler, derived from {@code docs/history/contracts/P6.5.md}.
 * Each test names the contract row it encodes — {@code P6.5#O<n>} — in its {@code spec:} line.
 */
class VerificationSamplerTest {

    private static MutantKey key(String h) {
        return MutantKey.of(h, "op", "d");
    }

    @Test
    void rateZeroSamplesNothing() {
        // spec: P6.5#O1 — verifyRate 0 (the default) samples no mutant, preserving today's behaviour.
        assertFalse(VerificationSampler.sample(key("aaaa"), 0.0));
        assertFalse(VerificationSampler.sample(key("bbbb"), 0.0));
        assertFalse(VerificationSampler.sample(key("cccc"), 0.0));
    }

    @Test
    void rateOneSamplesEverything() {
        // spec: P6.5#O2 — a key whose hash falls below the rate is sampled; rate 1.0 is the whole range.
        assertTrue(VerificationSampler.sample(key("aaaa"), 1.0));
        assertTrue(VerificationSampler.sample(key("bbbb"), 1.0));
        assertTrue(VerificationSampler.sample(key("cccc"), 1.0));
    }

    @Test
    void samplingIsDeterministic() {
        // spec: P6.5#O5 — the same key at the same rate yields the same decision (no RNG).
        for (String h : new String[] {"aaaa", "bbbb", "cccc", "dddd", "eeee"}) {
            MutantKey k = key(h);
            assertEquals(VerificationSampler.sample(k, 0.5), VerificationSampler.sample(k, 0.5),
                    "the same key at the same rate must decide identically");
        }
    }

    @Test
    void nanRateSamplesNothing() {
        // spec: P6.5 failure behaviour — a NaN rate is "not a number" and treated as off (never samples).
        assertFalse(VerificationSampler.sample(key("aaaa"), Double.NaN));
    }
}

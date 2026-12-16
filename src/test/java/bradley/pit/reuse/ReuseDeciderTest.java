/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for {@link ReuseDecider}, derived from {@code docs/history/contracts/P6.1.md}.
 * Each test names the contract row it encodes in its {@code spec:} line.
 */
class ReuseDeciderTest {

    private final ReuseDecider decider = new ReuseDecider();

    @Test
    void killedPriorIsReusedWithItsKillingTest() {
        // spec: P6.1#O1 — a KILLED prior on a matching key is reused as KILLED, not re-run, and it
        // keeps the killing test so the report still names what caught it.
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        Optional<MutantResult> decision = decider.decide(prior);

        assertTrue(decision.isPresent(), "a KILLED prior is reused");
        assertEquals(MutantStatus.KILLED, decision.get().getStatus());
        assertEquals("com.example.T", decision.get().killingTest(),
                "the killing test is carried through the reuse");
    }

    @Test
    void timedOutPriorIsReused() {
        // spec: P6.1#I3 — TIMED_OUT is a stable verdict and is reused, matching upstream.
        Optional<MutantResult> decision =
                decider.decide(MutantResult.of(MutantStatus.TIMED_OUT, null));

        assertTrue(decision.isPresent(), "a TIMED_OUT prior is reused");
        assertEquals(MutantStatus.TIMED_OUT, decision.get().getStatus());
    }

    @Test
    void absentPriorReruns() {
        // spec: P6.1#O3 — a mutant with no prior result is re-run, never a guessed verdict.
        assertTrue(decider.decide(null).isEmpty(), "no prior result -> re-run");
    }

    @Test
    void survivedPriorReruns() {
        // spec: P6.1#O2 — SURVIVED reuse is deferred to P6.3 (coverage tracking), so a survivor
        // re-runs: a test added since the last run may now kill it.
        assertTrue(decider.decide(MutantResult.of(MutantStatus.SURVIVED, null)).isEmpty(),
                "a SURVIVED prior re-runs, not reused");
    }

    @Test
    void brokenPriorReruns() {
        // spec: P6.1#O6 — a broken prior verdict is re-run, not reused.
        for (MutantStatus broken : new MutantStatus[] {
                MutantStatus.RUN_ERROR,
                MutantStatus.MEMORY_ERROR,
                MutantStatus.NON_VIABLE,
                MutantStatus.NO_COVERAGE,
                MutantStatus.EQUIVALENT,
                MutantStatus.UNSTABLE_KILL}) {
            assertTrue(decider.decide(MutantResult.of(broken, null)).isEmpty(),
                    broken + " prior re-runs");
        }
    }
}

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
 * Blind acceptance tests for the coverage-aware
 * {@link ReuseDecider#decide(MutantResult, String, String)} overload, derived from
 * {@code docs/history/contracts/P6.3.md}. Each test names the contract row it encodes in its {@code spec:}
 * line.
 */
class ReuseDeciderCoverageTest {

    private static final String FINGERPRINT = "fpA";
    private static final String CHANGED = "fpB";

    private final ReuseDecider decider = new ReuseDecider();

    @Test
    void killedPriorWithChangedKillingTestReruns() {
        // spec: P6.3#O1, P6.3#I1 — the killing test's body changed, so the fingerprint changed and
        // the stale KILLED verdict is not trusted: the mutant re-runs.
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        Optional<MutantResult> decision = decider.decide(prior, FINGERPRINT, CHANGED);

        assertTrue(decision.isEmpty(), "a KILLED prior whose fingerprint changed re-runs");
    }

    @Test
    void killedPriorWithUnchangedKillingTestIsReused() {
        // spec: P6.3#O2 — the killing test and production are unchanged, so the fingerprint is
        // unchanged and the mutant is reused as KILLED.
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        Optional<MutantResult> decision = decider.decide(prior, FINGERPRINT, FINGERPRINT);

        assertTrue(decision.isPresent(), "a KILLED prior with unchanged coverage is reused");
        assertEquals(MutantStatus.KILLED, decision.get().getStatus());
        assertEquals("com.example.T", decision.get().killingTest(),
                "the killing test is carried through the reuse");
    }

    @Test
    void survivedPriorWithUnchangedCoverageIsReused() {
        // spec: P6.3#O3, P6.3#I2 — an unchanged survivor is reused as SURVIVED, discharging the
        // deferred survivor reuse.
        MutantResult prior = MutantResult.of(MutantStatus.SURVIVED, null);

        Optional<MutantResult> decision = decider.decide(prior, FINGERPRINT, FINGERPRINT);

        assertTrue(decision.isPresent(), "a SURVIVED prior with unchanged coverage is reused");
        assertEquals(MutantStatus.SURVIVED, decision.get().getStatus());
    }

    @Test
    void survivedPriorWithAddedCoveringTestReruns() {
        // spec: P6.3#O4 — a new covering test is added, so the fingerprint changes and the survivor
        // re-runs (the new test may kill it).
        Optional<MutantResult> decision =
                decider.decide(MutantResult.of(MutantStatus.SURVIVED, null), FINGERPRINT, CHANGED);

        assertTrue(decision.isEmpty(), "a SURVIVED prior with an added covering test re-runs");
    }

    @Test
    void survivedPriorWithEditedCoveringTestReruns() {
        // spec: P6.3#O5 — a covering test's body changes, so the fingerprint changes and the
        // survivor re-runs (the edit may now kill it).
        Optional<MutantResult> decision =
                decider.decide(MutantResult.of(MutantStatus.SURVIVED, null), FINGERPRINT, CHANGED);

        assertTrue(decision.isEmpty(), "a SURVIVED prior with an edited covering test re-runs");
    }

    @Test
    void killedPriorWithUnrelatedTestChangeIsReused() {
        // spec: P6.3#O6 — an unrelated test (not covering the class) changes, so the class's
        // fingerprint is unchanged and the mutant is reused.
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        Optional<MutantResult> decision = decider.decide(prior, FINGERPRINT, FINGERPRINT);

        assertTrue(decision.isPresent(), "a KILLED prior with an unchanged class fingerprint is reused");
    }

    @Test
    void mutantWithChangedReferencedFixtureReruns() {
        // spec: P6.3#O7 — a fixture/helper the covering test references changes, so the test's
        // closure hash (and the fingerprint) changes and the mutant re-runs.
        MutantResult killed = MutantResult.of(MutantStatus.KILLED, "com.example.T");
        MutantResult survived = MutantResult.of(MutantStatus.SURVIVED, null);

        assertTrue(decider.decide(killed, FINGERPRINT, CHANGED).isEmpty(),
                "a KILLED prior whose fixture changed re-runs");
        assertTrue(decider.decide(survived, FINGERPRINT, CHANGED).isEmpty(),
                "a SURVIVED prior whose fixture changed re-runs");
    }

    @Test
    void renamedOrReformattedCoveringTestIsReused() {
        // spec: P6.3#O8, P6.3#I4 — a rename/reformat leaves the content hash fixed, so the
        // fingerprint is unchanged and the mutant is reused (content-addressed, not name-based).
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        Optional<MutantResult> decision = decider.decide(prior, FINGERPRINT, FINGERPRINT);

        assertTrue(decision.isPresent(), "a renamed/reformatted covering test keeps the verdict");
    }

    @Test
    void nullPriorReruns() {
        // spec: P6.3#I3 — an absent prior re-runs: never a guessed verdict.
        assertTrue(decider.decide(null, FINGERPRINT, FINGERPRINT).isEmpty(), "no prior -> re-run");
    }

    @Test
    void missingFingerprintReruns() {
        // spec: P6.3#I3 — a null prior or current fingerprint re-runs rather than guess (conservative).
        MutantResult prior = MutantResult.of(MutantStatus.KILLED, "com.example.T");

        assertTrue(decider.decide(prior, null, FINGERPRINT).isEmpty(),
                "a null prior fingerprint re-runs");
        assertTrue(decider.decide(prior, FINGERPRINT, null).isEmpty(),
                "a null current fingerprint re-runs");
    }

    @Test
    void brokenPriorRerunsRegardlessOfFingerprint() {
        // spec: P6.3#I3 — a broken verdict re-runs by definition, fingerprint or no.
        for (MutantStatus broken : new MutantStatus[] {
                MutantStatus.RUN_ERROR,
                MutantStatus.MEMORY_ERROR,
                MutantStatus.NON_VIABLE,
                MutantStatus.NO_COVERAGE,
                MutantStatus.EQUIVALENT,
                MutantStatus.UNSTABLE_KILL}) {
            assertTrue(decider.decide(MutantResult.of(broken, null), FINGERPRINT, FINGERPRINT).isEmpty(),
                    broken + " prior re-runs even with unchanged coverage");
        }
    }
}

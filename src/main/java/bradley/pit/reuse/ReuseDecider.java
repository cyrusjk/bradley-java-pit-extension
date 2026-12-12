/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Decides whether a mutant's prior result is safe to reuse. Reuse is conservative: only a verdict
 * that cannot have been invalidated by a change to the mutant's own method is reused — {@code
 * KILLED} (the method's bytecode is unchanged and it was killed, so it is still killed) and
 * {@code TIMED_OUT} (intrinsic to the mutant's behaviour). A {@code SURVIVED} prior re-runs,
 * because a test added since the last run may kill it; SURVIVED reuse lands with P6.3 coverage
 * tracking. A broken verdict re-runs by definition. An absent prior re-runs — never a guessed
 * verdict.
 */
public final class ReuseDecider {

    /** The result to reuse, or empty to re-run. */
    public Optional<MutantResult> decide(@Nullable MutantResult prior) {
        if (prior == null) {
            return Optional.empty();
        }
        MutantStatus status = prior.getStatus();
        if (status == MutantStatus.KILLED) {
            return Optional.of(prior);
        }
        if (status == MutantStatus.TIMED_OUT) {
            return Optional.of(MutantResult.of(MutantStatus.TIMED_OUT, null));
        }
        return Optional.empty();
    }

    /**
     * The coverage-aware decision (P6.3): reuse a verdict only when the class coverage fingerprint is
     * unchanged between runs, in addition to the key match. A fingerprint change — a covering test
     * added, removed, or edited — re-runs; an unchanged fingerprint also makes {@code SURVIVED} safe
     * to reuse (the P6.1 deferral). A missing prior or a missing fingerprint re-runs, never guesses.
     */
    public Optional<MutantResult> decide(
            @Nullable MutantResult prior,
            @Nullable String priorFingerprint,
            @Nullable String currentFingerprint) {
        if (prior == null) {
            return Optional.empty();
        }
        if (priorFingerprint == null || currentFingerprint == null
                || !priorFingerprint.equals(currentFingerprint)) {
            return Optional.empty();
        }
        MutantStatus status = prior.getStatus();
        if (status == MutantStatus.KILLED) {
            return Optional.of(prior);
        }
        if (status == MutantStatus.TIMED_OUT) {
            return Optional.of(MutantResult.of(MutantStatus.TIMED_OUT, null));
        }
        if (status == MutantStatus.SURVIVED) {
            return Optional.of(prior);
        }
        return Optional.empty();
    }
}

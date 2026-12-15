/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.ClosureHash;
import bradley.pit.collect.ResultCollector;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.run.ClassPathIndex;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.CoverageDatabase;
import org.pitest.coverage.TestInfo;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.History;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The reuse engine: reads the prior run's mutant→result map and per-class coverage fingerprints,
 * reuses a mutant's verdict when its key is unchanged and its class's covering tests are unchanged
 * (P6.3), and writes this run's map back through the SPI's writer. Read-modify-write. Reuse is
 * conservative: any doubt re-runs (see {@link ReuseDecider}). On a {@code verifyRate} above zero
 * (P6.5), a deterministic sample of reused mutants is re-run anyway and its fresh verdict compared
 * to the reused one, reporting any disagreement.
 */
@Slf4j
public final class ReuseHistory implements History {

    private final Function<MutationDetails, MutantKey> keyer;
    private final ReuseDecider decider;
    private final Map<MutantKey, MutantResult> prior;
    private final Map<String, String> priorFingerprints;
    private final ClassPathIndex testIndex;
    private final double verifyRate;
    private final PrintStream reportSink;
    private final Map<MutantKey, MutantResult> current = new LinkedHashMap<>();
    private final Map<String, String> currentFingerprints = new HashMap<>();
    private final PrintWriter output;

    // P6.5: a sampled mutant's would-be-reused verdict, removed once its fresh verdict arrives.
    private final Map<MutantKey, MutantResult> sampled = new HashMap<>();
    private int sampledCount;
    private int mismatchCount;

    private CoverageDatabase coverageData;

    ReuseHistory(
            Function<MutationDetails, MutantKey> keyer,
            ReuseDecider decider,
            Map<MutantKey, MutantResult> prior,
            Map<String, String> priorFingerprints,
            ClassPathIndex testIndex,
            double verifyRate,
            PrintStream reportSink,
            PrintWriter output) {
        this.keyer = keyer;
        this.decider = decider;
        this.prior = prior;
        this.priorFingerprints = priorFingerprints;
        this.testIndex = testIndex;
        this.verifyRate = verifyRate;
        this.reportSink = reportSink;
        this.output = output;
    }

    @Override
    public void initialize() {
        // prior is read at construction (the factory opens the Reader); nothing to do here.
    }

    @Override
    public void processCoverage(CoverageDatabase coverageData) {
        // Capture the coverage database; per-class fingerprints are computed lazily in analyse.
        this.coverageData = coverageData;
    }

    @Override
    public List<MutationResult> analyse(List<MutationDetails> mutants) {
        List<MutationResult> results = new ArrayList<>(mutants.size());
        for (MutationDetails mutant : mutants) {
            MutantKey key = keyer.apply(mutant);
            String className = mutant.getId().getLocation().getClassName().asJavaName();
            String priorFingerprint = priorFingerprints.get(className);
            String currentFingerprint = currentFingerprintOf(className);
            Optional<MutantResult> reused =
                    decider.decide(prior.get(key), priorFingerprint, currentFingerprint);
            if (reused.isPresent()) {
                log.debug("Reuse verdict for {}.{}: {}", className, mutant.getMethod(),
                        reused.get().getStatus());
                if (VerificationSampler.sample(key, verifyRate)) {
                    // Sample the reuse assumption: re-run and compare the fresh verdict (P6.5).
                    sampled.put(key, reused.get());
                    sampledCount++;
                    results.add(notAnalysed(mutant));
                } else {
                    // Record here as well as in recordResult: idempotent, but complete even if PIT's
                    // interceptor does not route a reused result back through recordResult.
                    current.put(key, reused.get());
                    results.add(new MutationResult(mutant, statusPair(reused.get())));
                }
            } else {
                log.debug("Reuse verdict for {}.{}: re-run", className, mutant.getMethod());
                results.add(notAnalysed(mutant));
            }
        }
        return results;
    }

    @Override
    public void recordResult(MutationResult result) {
        MutantKey key = keyer.apply(result.getDetails());
        MutantResult fresh = MutantResult.of(
                ResultCollector.statusOf(result.getStatus()), result.getKillingTest().orElse(null));
        MutantResult wouldBe = sampled.remove(key);
        if (wouldBe != null && wouldBe.getStatus() != fresh.getStatus()) {
            mismatchCount++;
            MutationDetails details = result.getDetails();
            reportSink.println("bradley-reuse: verdict changed for " + details.getClassName().asJavaName()
                    + "." + details.getMethod() + ":" + details.getLineNumber()
                    + " (" + key.getOperatorId() + "/" + key.getDeltaSignature() + "): reused "
                    + wouldBe.getStatus() + ", fresh " + fresh.getStatus());
        }
        current.put(key, fresh);
    }

    @Override
    public void close() {
        log.debug("Verification sample: {} of {} mutants", sampledCount, current.size());
        if (mismatchCount > 0) {
            reportSink.println("bradley-reuse: " + mismatchCount + " of " + sampledCount
                    + " sampled mutants changed verdict — the reuse history may be stale; "
                    + "consider a full re-run");
        }
        try {
            Baseline.of(current, getNonNullFingerprints()).write(output);
            output.flush();
            if (output.checkError()) {
                throw new IOException("print writer reported an error");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("failed to write reuse history", e);
        }
    }

    private static MutationResult notAnalysed(MutationDetails mutant) {
        return new MutationResult(mutant, MutationStatusTestPair.notAnalysed(
                0, DetectionStatus.NOT_STARTED, Collections.emptyList()));
    }

    /** The class's coverage fingerprint for this run, computed once and cached (null when absent). */
    private String currentFingerprintOf(String className) {
        if (currentFingerprints.containsKey(className)) {
            return currentFingerprints.get(className);
        }
        String fingerprint = computeFingerprint(className);
        currentFingerprints.put(className, fingerprint);
        return fingerprint;
    }

    /**
     * The fingerprint of the tests covering {@code className}: the coverage hash over the covering
     * tests' closure hashes. Null when the class has no coverage (or the data is unavailable), so the
     * decider re-runs — a survivor with no covering test cannot be trusted.
     */
    private String computeFingerprint(String className) {
        if (coverageData == null) {
            return null;
        }
        try {
            Collection<TestInfo> tests = coverageData.getTestsForClass(ClassName.fromString(className));
            if (tests.isEmpty()) {
                return null;
            }
            List<String> closureHashes = new ArrayList<>();
            for (TestInfo test : tests) {
                String testClass = TestInfo.toDefiningClassName().apply(test).asJavaName();
                closureHashes.add(ClosureHash.computeClass(
                        testIndex.getProjectClasses(),
                        testIndex.getJarHash(),
                        testIndex.getProjectClassNames(),
                        testIndex.getRtaPolicy(),
                        testClass));
            }
            return CoverageFingerprint.compute(closureHashes);
        } catch (IllegalStateException | IllegalArgumentException e) {
            // A test (or a project class its closure reaches) whose bytes cannot be read, or a
            // reference that fails to resolve, re-runs rather than crash: reuse is an optimisation,
            // so its failure mode is slower, never wrong.
            return null;
        }
    }

    /** The fingerprints to persist, dropping the null (no-coverage) placeholders. */
    private Map<String, String> getNonNullFingerprints() {
        Map<String, String> stored = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : currentFingerprints.entrySet()) {
            if (entry.getValue() != null) {
                stored.put(entry.getKey(), entry.getValue());
            }
        }
        return stored;
    }

    /** The reused verdict as a PIT status pair; only the reusable statuses are reachable. */
    private static MutationStatusTestPair statusPair(MutantResult reused) {
        DetectionStatus status;
        switch (reused.getStatus()) {
            case KILLED:
                status = DetectionStatus.KILLED;
                break;
            case TIMED_OUT:
                status = DetectionStatus.TIMED_OUT;
                break;
            case SURVIVED:
                status = DetectionStatus.SURVIVED;
                break;
            default:
                throw new IllegalArgumentException("not reusable: " + reused.getStatus());
        }
        return new MutationStatusTestPair(0, status, reused.killingTest());
    }
}

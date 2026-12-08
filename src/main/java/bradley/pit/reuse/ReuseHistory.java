/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.baseline.Baseline;
import bradley.pit.collect.ResultCollector;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.pitest.coverage.CoverageDatabase;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.History;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The reuse engine: reads the prior run's mutant→result map, reuses a mutant's verdict when its
 * key is unchanged, and writes this run's map back through the SPI's writer. Read-modify-write —
 * the SPI's overwrite carries the single retained snapshot forward; the longitudinal retention
 * knob (prune-to-N) is layered on later. Reuse is conservative: any doubt re-runs
 * (see {@link ReuseDecider}).
 */
public final class ReuseHistory implements History {

    private final Function<MutationDetails, MutantKey> keyer;
    private final ReuseDecider decider;
    private final Map<MutantKey, MutantResult> prior;
    private final Map<MutantKey, MutantResult> current = new LinkedHashMap<>();
    private final PrintWriter output;

    ReuseHistory(
            Function<MutationDetails, MutantKey> keyer,
            ReuseDecider decider,
            Map<MutantKey, MutantResult> prior,
            PrintWriter output) {
        this.keyer = keyer;
        this.decider = decider;
        this.prior = prior;
        this.output = output;
    }

    @Override
    public void initialize() {
        // prior is read at construction (the factory opens the Reader); nothing to do here.
    }

    @Override
    public void processCoverage(CoverageDatabase coverageData) {
        // Coverage-unchanged check is P6.3; P6.1 reuses on the key alone.
    }

    @Override
    public List<MutationResult> analyse(List<MutationDetails> mutants) {
        List<MutationResult> results = new ArrayList<>(mutants.size());
        for (MutationDetails mutant : mutants) {
            MutantKey key = keyer.apply(mutant);
            Optional<MutantResult> reused = decider.decide(prior.get(key));
            if (reused.isPresent()) {
                // Record here as well as in recordResult: idempotent, but complete even if PIT's
                // interceptor does not route a reused result back through recordResult.
                current.put(key, reused.get());
                results.add(new MutationResult(mutant, statusPair(reused.get())));
            } else {
                results.add(new MutationResult(
                        mutant, MutationStatusTestPair.notAnalysed(
                                0, DetectionStatus.NOT_STARTED, Collections.emptyList())));
            }
        }
        return results;
    }

    @Override
    public void recordResult(MutationResult result) {
        MutantKey key = keyer.apply(result.getDetails());
        MutantStatus status = ResultCollector.statusOf(result.getStatus());
        String killingTest = result.getKillingTest().orElse(null);
        current.put(key, MutantResult.of(status, killingTest));
    }

    @Override
    public void close() {
        try {
            Baseline.of(current).write(output);
            output.flush();
            if (output.checkError()) {
                throw new IOException("print writer reported an error");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("failed to write reuse history", e);
        }
    }

    /** The reused verdict as a PIT status pair; only the two reusable statuses are reachable. */
    private static MutationStatusTestPair statusPair(MutantResult reused) {
        DetectionStatus status;
        switch (reused.status()) {
            case KILLED:
                status = DetectionStatus.KILLED;
                break;
            case TIMED_OUT:
                status = DetectionStatus.TIMED_OUT;
                break;
            default:
                throw new IllegalArgumentException("not reusable: " + reused.status());
        }
        return new MutationStatusTestPair(0, status, reused.killingTest());
    }
}

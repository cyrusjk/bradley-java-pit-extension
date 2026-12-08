/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Collects a PIT run's results into Bradley's {@code Map<MutantKey, MutantResult>}. The keyer is the
 * only place the collector learns a mutant's identity, so it is source-agnostic.
 */
public final class ResultCollector implements MutationResultListener {

    private final Function<MutationDetails, MutantKey> keyer;
    private final Map<MutantKey, MutantResult> results = new LinkedHashMap<>();

    public ResultCollector(Function<MutationDetails, MutantKey> keyer) {
        this.keyer = keyer;
    }

    @Override
    public void runStart() {
        results.clear();
    }

    @Override
    public void handleMutationResult(ClassMutationResults classResults) {
        for (MutationResult result : classResults.getMutations()) {
            MutantKey key = keyer.apply(result.getDetails());
            MutantStatus status = statusOf(result.getStatus());
            String killingTest = result.getKillingTest().orElse(null);
            results.put(key, MutantResult.of(status, killingTest));
        }
    }

    @Override
    public void runEnd() {
        // The map is complete once handleMutationResult has seen every class.
    }

    public Map<MutantKey, MutantResult> results() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(results));
    }

    public static MutantStatus statusOf(DetectionStatus status) {
        switch (status) {
            case KILLED:
                return MutantStatus.KILLED;
            case SURVIVED:
                return MutantStatus.SURVIVED;
            case TIMED_OUT:
                return MutantStatus.TIMED_OUT;
            case NON_VIABLE:
                return MutantStatus.NON_VIABLE;
            case MEMORY_ERROR:
                return MutantStatus.MEMORY_ERROR;
            case RUN_ERROR:
                return MutantStatus.RUN_ERROR;
            case NO_COVERAGE:
                return MutantStatus.NO_COVERAGE;
            case EQUIVALENT:
                // PIT detected the mutant as behaviorally equivalent: it is a proven no-op, not a
                // missed test, so it must not read as a SURVIVED (which would deflate the score).
                return MutantStatus.EQUIVALENT;
            case NOT_STARTED:
            case STARTED:
                // The run did not reach a verdict for this mutant.
                return MutantStatus.RUN_ERROR;
        }
        throw new AssertionError("unreachable: " + status);
    }
}

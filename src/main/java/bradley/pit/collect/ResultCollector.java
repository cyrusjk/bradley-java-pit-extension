/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import java.util.Map;
import java.util.function.Function;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * S1 skeleton. Maps a PIT run's results into Bradley's {@code Map<MutantKey, MutantResult>}.
 */
public final class ResultCollector implements MutationResultListener {

    public ResultCollector(Function<MutationDetails, MutantKey> keyer) {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — handleMutationResult is S5");
    }

    @Override
    public void runStart() {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — runStart is S5");
    }

    @Override
    public void handleMutationResult(ClassMutationResults results) {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — handleMutationResult is S5");
    }

    @Override
    public void runEnd() {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — runEnd is S5");
    }

    @SuppressWarnings("DoNotCallSuggester")
    public Map<MutantKey, MutantResult> results() {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — results is S5");
    }

    @SuppressWarnings("DoNotCallSuggester")
    public static MutantStatus statusOf(DetectionStatus status) {
        throw new UnsupportedOperationException("P5.5 S1 skeleton — statusOf is S5");
    }
}

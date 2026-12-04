/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/** Registers the family alias {@code bradley.REMOVE_STREAM_STAGE} for the removal roles. */
public final class RemoveStreamStageGroup implements MutatorGroup {

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        mutators.put("bradley.REMOVE_STREAM_STAGE", gather(mutators,
                RemoveStreamFilterMutator.ID, StrictRemoveStreamFilterMutator.ID,
                RemoveStreamSortedMutator.ID, StrictRemoveStreamSortedMutator.ID,
                RemoveStreamDistinctMutator.ID,
                RemoveStreamLimitMutator.ID, StrictRemoveStreamLimitMutator.ID,
                RemoveStreamSkipMutator.ID, StrictRemoveStreamSkipMutator.ID));
    }
}

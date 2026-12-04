/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/** Registers the family alias {@code bradley.REMOVE_STREAM_STAGE} for the removal roles. */
public final class RemoveStreamStageGroup implements MutatorGroup {

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        // Swap forms only: the strict forms buffer the method to delete the argument expression and
        // cannot share a run (P1.5 Amendment 3), so the family alias selects the default removal.
        mutators.put("bradley.REMOVE_STREAM_STAGE", gather(mutators,
                RemoveStreamFilterMutator.ID,
                RemoveStreamSortedMutator.ID,
                RemoveStreamDistinctMutator.ID,
                RemoveStreamLimitMutator.ID,
                RemoveStreamSkipMutator.ID));
    }
}

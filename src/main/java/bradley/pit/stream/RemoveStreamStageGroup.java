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
        // Swap forms only: the strict forms delete the argument expression too, which is a different,
        // opt-in semantic, so the family alias selects the default (swap) removal.
        mutators.put("bradley.REMOVE_STREAM_STAGE", gather(mutators,
                RemoveStreamFilterMutator.ID,
                RemoveStreamSortedMutator.ID,
                RemoveStreamDistinctMutator.ID,
                RemoveStreamLimitMutator.ID,
                RemoveStreamSkipMutator.ID));
    }
}

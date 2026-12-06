/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/** Registers the family alias {@code bradley.SCREENING} for all five screening-mutation operators. */
public final class ScreeningGroup implements MutatorGroup {

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        mutators.put("bradley.SCREENING", gather(mutators,
                ScreeningVoidMutator.ID,
                ScreeningBooleanMutator.ID,
                ScreeningZeroMutator.ID,
                ScreeningEmptyMutator.ID,
                ScreeningNullMutator.ID));
    }
}

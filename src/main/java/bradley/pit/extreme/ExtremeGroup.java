/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.extreme;

import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/** Registers the family alias {@code bradley.EXTREME} for all five extreme-mutation operators. */
public final class ExtremeGroup implements MutatorGroup {

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        mutators.put("bradley.EXTREME", gather(mutators,
                ExtremeVoidMutator.ID,
                ExtremeBooleanMutator.ID,
                ExtremeZeroMutator.ID,
                ExtremeEmptyMutator.ID,
                ExtremeNullMutator.ID));
    }
}

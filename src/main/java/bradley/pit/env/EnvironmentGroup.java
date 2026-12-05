/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/** Registers the family alias {@code bradley.ENVIRONMENT} for all five environment operators. */
public final class EnvironmentGroup implements MutatorGroup {

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        mutators.put("bradley.ENVIRONMENT", gather(mutators,
                ClockEpochMutator.ID,
                LocaleTurkishMutator.ID,
                CharsetAsciiMutator.ID,
                CharsetIso88591Mutator.ID,
                EnvMissingMutator.ID));
    }
}

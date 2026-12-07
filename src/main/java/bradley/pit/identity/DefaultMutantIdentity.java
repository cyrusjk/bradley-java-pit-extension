/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.List;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Skeleton (S1): the derivation throws so the blind acceptance tests are red for the right reason.
 * The address, key and ordinal computation is S5's job.
 */
public final class DefaultMutantIdentity implements MutantIdentity {

    @Override
    public List<MutantAddress> addresses(MethodSource method, List<MutationDetails> mutants) {
        throw new UnsupportedOperationException("P3.1 S1 skeleton — addresses() is S5");
    }

    @Override
    public MutantKey key(MethodSource method, MutationDetails mutant) {
        throw new UnsupportedOperationException("P3.1 S1 skeleton — key() is S5");
    }
}

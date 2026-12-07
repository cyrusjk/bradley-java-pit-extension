/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.List;
import org.pitest.mutationtest.engine.MutationDetails;

/** Derives an address and a key for every mutant PIT reports for a method. */
public interface MutantIdentity {

    /** One result per PIT MutationDetails, in a deterministic order. */
    List<MutantAddress> addresses(MethodSource method, List<MutationDetails> mutants);

    MutantKey key(MethodSource method, MutationDetails mutant);
}

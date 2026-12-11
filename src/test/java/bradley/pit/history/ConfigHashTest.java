/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the P4.1 config-hash digest (I3): a pure function of the mutator set + features. */
class ConfigHashTest {

    @Test
    void sameMutatorsAndFeaturesYieldTheSameHash() {
        // spec: P4.1#I3 — the config hash is a pure function of the mutator set and feature strings;
        // identical inputs yield the identical hash, so a config is comparable across runs.
        String a = ConfigHash.of(List.of("bradley.FIELD_WRITES", "bradley.SWAP_PARAMS"), List.of());
        String b = ConfigHash.of(List.of("bradley.FIELD_WRITES", "bradley.SWAP_PARAMS"), List.of());
        assertEquals(a, b, "identical inputs yield an identical hash");
    }

    @Test
    void orderOfMutatorsDoesNotChangeTheHash() {
        // spec: P4.1#I3 — the mutator set is a set, not a sequence: the hash must not depend on the
        // iteration order the engine reports it in, or the same config reads as two configs.
        String a = ConfigHash.of(List.of("bradley.FIELD_WRITES", "bradley.SWAP_PARAMS"), List.of());
        String b = ConfigHash.of(List.of("bradley.SWAP_PARAMS", "bradley.FIELD_WRITES"), List.of());
        assertEquals(a, b, "mutator order is irrelevant to the hash");
    }

    @Test
    void aDifferentMutatorSetChangesTheHash() {
        // spec: P4.1#I3 — a changed mutator set must change the hash, or a config change would read
        // as status transitions instead of a re-baseline.
        String a = ConfigHash.of(List.of("bradley.FIELD_WRITES"), List.of());
        String b = ConfigHash.of(List.of("bradley.FIELD_WRITES", "bradley.SWAP_PARAMS"), List.of());
        assertNotEquals(a, b, "a changed mutator set changes the hash");
    }

    @Test
    void aDifferentFeatureStringChangesTheHash() {
        // spec: P4.1#I3 — the active feature strings are part of the config; a changed feature must
        // change the hash too, or a feature toggle would go undetected.
        String a = ConfigHash.of(List.of("bradley.FIELD_WRITES"), List.of("+bradley(coveragePath[x])"));
        String b = ConfigHash.of(List.of("bradley.FIELD_WRITES"), List.of("+bradley(historyPath[y])"));
        assertNotEquals(a, b, "a changed feature string changes the hash");
    }
}

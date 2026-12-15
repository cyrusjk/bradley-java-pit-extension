/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.OperatorRole;
import bradley.pit.accesspath.TypeRole;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The derived reporting taxonomy (contract P8.6). */
class TaxonomyTest {

    private static AccessPathDecision decision(TypeRole role, ApplicabilityPolicy policy,
            OperatorRole operator, boolean stateRead) {
        return AccessPathDecision.of(role, "inferred", operator, policy, "reason", null, stateRead);
    }

    private static MutationFinding survivor(
            String hash, String delta, MutantStatus status, AccessPathDecision accessPath) {
        return MutationFinding.of(
                MutantKey.of(hash, "bradley.FIELD_WRITES", delta), "Foo.java", 10, status,
                "desc", Stake.normal(), Set.of(), null, accessPath);
    }

    @Test
    void deadIsASurvivorWhoseFieldNothingReadsOnAMutatingPolicy() {
        // spec: P8.6#O6 — survived + fieldWrite + mutate policy + stateRead false → DEAD; the same
        // facts with stateRead true stay SURVIVED.
        MutationFinding dead = survivor("h", "d", MutantStatus.SURVIVED,
                decision(TypeRole.UNCLASSIFIED, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, false));
        assertEquals(Taxonomy.DEAD, Taxonomy.classify(dead, Set.of()));

        MutationFinding read = survivor("h", "d", MutantStatus.SURVIVED,
                decision(TypeRole.PLAIN_SERVICE, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, true));
        assertEquals(Taxonomy.SURVIVED, Taxonomy.classify(read, Set.of()));
    }

    @Test
    void unfalsifiableCoversBothSuppressAndRelocate() {
        // spec: P8.6#O7 — a survivor suppressed or relocated by the matrix is UNFALSIFIABLE; a
        // mutating policy is not.
        MutationFinding suppressed = survivor("h1", "d1", MutantStatus.SURVIVED,
                decision(TypeRole.CONFIG_HOLDER, ApplicabilityPolicy.SUPPRESS,
                        OperatorRole.FIELD_WRITE, false));
        MutationFinding relocated = survivor("h2", "d2", MutantStatus.SURVIVED,
                decision(TypeRole.GENERATED, ApplicabilityPolicy.RELOCATE,
                        OperatorRole.FIELD_WRITE, false));
        MutationFinding mutated = survivor("h3", "d3", MutantStatus.SURVIVED,
                decision(TypeRole.PLAIN_SERVICE, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, true));
        assertEquals(Taxonomy.UNFALSIFIABLE, Taxonomy.classify(suppressed, Set.of()));
        assertEquals(Taxonomy.UNFALSIFIABLE, Taxonomy.classify(relocated, Set.of()));
        assertEquals(Taxonomy.SURVIVED, Taxonomy.classify(mutated, Set.of()));
    }

    @Test
    void ineffectiveIsDeltaEqualityWithinOneMethod() {
        // spec: P8.6#O8 — two findings sharing method hash + delta signature duplicate; the same
        // signature under another method hash does not.
        MutationFinding first = survivor("h", "d", MutantStatus.SURVIVED, null);
        MutationFinding duplicate = survivor("h", "d", MutantStatus.SURVIVED, null);
        MutationFinding otherMethod = survivor("other", "d", MutantStatus.SURVIVED, null);
        Set<String> duplicates =
                Taxonomy.duplicateDeltaSignatures(List.of(first, duplicate, otherMethod));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(first, duplicates));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(duplicate, duplicates));
        assertEquals(Taxonomy.SURVIVED, Taxonomy.classify(otherMethod, duplicates));
    }

    @Test
    void nonSurvivorsAndFindingsWithoutFactsGetNoDeathClaim() {
        // spec: P8.6#O9, P8.6#I4 — a killed finding has no classification whatever its facts; a
        // survivor without access-path facts is SURVIVED, not DEAD.
        MutationFinding killed = survivor("h", "d", MutantStatus.KILLED,
                decision(TypeRole.UNCLASSIFIED, ApplicabilityPolicy.MUTATE,
                        OperatorRole.FIELD_WRITE, false));
        assertNull(Taxonomy.classify(killed, Set.of()));

        MutationFinding noFacts = survivor("h", "d", MutantStatus.SURVIVED, null);
        assertEquals(Taxonomy.SURVIVED, Taxonomy.classify(noFacts, Set.of()));
    }

    @Test
    void everyClassificationCarriesItsReviewerAction() {
        // spec: P8.6#I4 — the vocabulary is the four §5 statuses, each with a non-empty reviewer
        // action (the substrate for access-path-derived remediation).
        assertEquals(4, Taxonomy.values().length);
        for (Taxonomy taxonomy : Taxonomy.values()) {
            assertFalse(taxonomy.reviewerAction().isEmpty(), taxonomy.name());
            assertTrue(List.of("SURVIVED", "UNFALSIFIABLE", "INEFFECTIVE", "DEAD")
                    .contains(taxonomy.name()));
        }
    }
}

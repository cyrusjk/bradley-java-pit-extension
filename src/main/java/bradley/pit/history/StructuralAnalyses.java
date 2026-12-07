/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Structural analyses of the mutant↔test kill graph: test clusters, orphan tests, equivalence
 * clusters, and the operator-role × class matrix. Diagnostics, not the score.
 */
@SuppressWarnings("DoNotCallSuggester") // S1 skeleton placeholders; removed in S5
public final class StructuralAnalyses {

    private StructuralAnalyses() {}

    public static StructuralAnalyses of(
            Map<MutantKey, MutantResult> results,
            Map<MutantKey, MutantAddress> addresses,
            Set<String> allTests) {
        throw new UnsupportedOperationException("P4.4 S1 skeleton — of() is S5");
    }

    public List<Set<String>> testClusters() {
        throw new UnsupportedOperationException("P4.4 S1 skeleton — testClusters() is S5");
    }

    public Set<String> orphanTests() {
        throw new UnsupportedOperationException("P4.4 S1 skeleton — orphanTests() is S5");
    }

    public List<Set<MutantKey>> equivalenceClusters() {
        throw new UnsupportedOperationException("P4.4 S1 skeleton — equivalenceClusters() is S5");
    }

    public Map<String, Map<String, SurvivalRate>> operatorRoleMatrix() {
        throw new UnsupportedOperationException("P4.4 S1 skeleton — operatorRoleMatrix() is S5");
    }
}

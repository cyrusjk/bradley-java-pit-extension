/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Structural analyses of the mutant↔test kill graph: orphan tests, equivalence clusters of
 * survivors, and the operator-role × class matrix. Diagnostics, not the score.
 */
public final class StructuralAnalyses {

    private final Set<String> orphans;
    private final List<Set<MutantKey>> equivalenceClusters;
    private final Map<String, Map<String, SurvivalRate>> matrix;

    private StructuralAnalyses(
            Set<String> orphans,
            List<Set<MutantKey>> equivalenceClusters,
            Map<String, Map<String, SurvivalRate>> matrix) {
        this.orphans = Set.copyOf(orphans);
        this.equivalenceClusters = List.copyOf(equivalenceClusters);
        Map<String, Map<String, SurvivalRate>> immutableMatrix = new TreeMap<>();
        for (Map.Entry<String, Map<String, SurvivalRate>> entry : matrix.entrySet()) {
            immutableMatrix.put(entry.getKey(), Map.copyOf(entry.getValue()));
        }
        this.matrix = Map.copyOf(immutableMatrix);
    }

    public static StructuralAnalyses of(
            Map<MutantKey, MutantResult> results,
            Map<MutantKey, MutantAddress> addresses,
            Set<String> allTests) {
        Set<String> killers = new LinkedHashSet<>();
        Map<String, List<MutantKey>> survivorsBySignature = new LinkedHashMap<>();
        // (className, operatorId) -> [killed, survived]
        Map<String, Map<String, int[]>> roleCounts = new TreeMap<>();

        for (Map.Entry<MutantKey, MutantResult> entry : results.entrySet()) {
            MutantKey key = entry.getKey();
            MutantResult result = entry.getValue();

            if (result.killingTest() != null) {
                killers.add(result.killingTest());
            }

            if (result.getStatus() == MutantStatus.SURVIVED) {
                survivorsBySignature
                        .computeIfAbsent(key.getDeltaSignature(), k -> new ArrayList<>())
                        .add(key);
            }

            if (result.getStatus() == MutantStatus.KILLED || result.getStatus() == MutantStatus.SURVIVED) {
                MutantAddress address = addresses.get(key);
                if (address != null) {
                    int[] counts = roleCounts
                            .computeIfAbsent(address.getClassName(), k -> new TreeMap<>())
                            .computeIfAbsent(key.getOperatorId(), k -> new int[2]);
                    if (result.getStatus() == MutantStatus.KILLED) {
                        counts[0]++;
                    } else {
                        counts[1]++;
                    }
                }
            }
        }

        Set<String> orphans = new LinkedHashSet<>(allTests);
        orphans.removeAll(killers);

        List<Set<MutantKey>> clusters = new ArrayList<>(survivorsBySignature.size());
        for (List<MutantKey> group : survivorsBySignature.values()) {
            clusters.add(Set.copyOf(group));
        }

        Map<String, Map<String, SurvivalRate>> matrix = new TreeMap<>();
        for (Map.Entry<String, Map<String, int[]>> classEntry : roleCounts.entrySet()) {
            Map<String, SurvivalRate> byOperator = new TreeMap<>();
            for (Map.Entry<String, int[]> opEntry : classEntry.getValue().entrySet()) {
                int[] c = opEntry.getValue();
                byOperator.put(opEntry.getKey(), SurvivalRate.of(c[0], c[1]));
            }
            matrix.put(classEntry.getKey(), byOperator);
        }

        return new StructuralAnalyses(orphans, clusters, matrix);
    }

    public Set<String> getOrphanTests() {
        return orphans;
    }

    public List<Set<MutantKey>> equivalenceClusters() {
        return equivalenceClusters;
    }

    public Map<String, Map<String, SurvivalRate>> operatorRoleMatrix() {
        return matrix;
    }
}

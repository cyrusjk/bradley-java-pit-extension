/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantKey;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The longitudinal analyses of DESIGN §6.3, computed over a {@link HistoryStore}: the stable-survivor
 * ledger (and each survivor's age), and per-operator yield. All are derived from the reconstructed
 * snapshots, never read from a stored marker. The yield is computed over the latest snapshot.
 */
public final class HistoryAnalyses {

    private final HistoryStore store;

    private HistoryAnalyses(HistoryStore store) {
        this.store = store;
    }

    public static HistoryAnalyses of(HistoryStore store) {
        return new HistoryAnalyses(store);
    }

    public List<MutantRef> stableSurvivors(int minRuns) {
        Map<MutantKey, Integer> ages = getSurvivorAges();
        List<MutantRef> survivors = new ArrayList<>();
        for (Map.Entry<MutantKey, Integer> entry : ages.entrySet()) {
            if (entry.getValue() >= minRuns) {
                survivors.add(refFor(entry.getKey()));
            }
        }
        survivors.sort(
                Comparator.comparing((MutantRef r) -> r.getKey().getMethodContentHash())
                        .thenComparing(r -> r.getKey().getOperatorId())
                        .thenComparing(r -> r.getKey().getDeltaSignature()));
        return survivors;
    }

    public Map<MutantKey, Integer> getSurvivorAge() {
        Map<MutantKey, Integer> ages = new LinkedHashMap<>();
        Map<MutantKey, MutantResult> latest = getLatestResults();
        for (Map.Entry<MutantKey, MutantResult> entry : latest.entrySet()) {
            if (entry.getValue().getStatus() == MutantStatus.SURVIVED) {
                ages.put(entry.getKey(), consecutiveSurvived(entry.getKey()));
            }
        }
        return ages;
    }

    public Map<String, OperatorYield> operatorYield() {
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (Map.Entry<MutantKey, MutantResult> entry : getLatestResults().entrySet()) {
            int[] c = counts.computeIfAbsent(entry.getKey().getOperatorId(), k -> new int[2]);
            c[0]++;
            if (entry.getValue().getStatus() == MutantStatus.SURVIVED) {
                c[1]++;
            }
        }
        Map<String, OperatorYield> yields = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> entry : counts.entrySet()) {
            yields.put(entry.getKey(), OperatorYield.of(entry.getValue()[0], entry.getValue()[1]));
        }
        return yields;
    }

    private Map<MutantKey, Integer> getSurvivorAges() {
        return getSurvivorAge();
    }

    private int consecutiveSurvived(MutantKey key) {
        List<RunHeader> runs = store.getRuns();
        int count = 0;
        for (int i = runs.size() - 1; i >= 0; i--) {
            MutantResult result = store.snapshot(i).getResults().get(key);
            if (result == null || result.getStatus() != MutantStatus.SURVIVED) {
                break;
            }
            count++;
            // a configHash change into this run is a re-baseline boundary: the streak does not span it
            if (i > 0 && !runs.get(i).getConfigHash().equals(runs.get(i - 1).getConfigHash())) {
                break;
            }
        }
        return count;
    }

    private Map<MutantKey, MutantResult> getLatestResults() {
        if (store.getRuns().isEmpty()) {
            return Map.of();
        }
        return store.snapshot(store.getRuns().size() - 1).getResults();
    }

    private MutantRef refFor(MutantKey key) {
        MutantRef ref = store.getRefs().get(key);
        if (ref == null) {
            throw new IllegalStateException("no ref recorded for mutant " + key);
        }
        return ref;
    }
}

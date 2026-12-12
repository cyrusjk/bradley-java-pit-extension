/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Computes the delta between two runs: given the previous and current mutant→result maps (plus the
 * current run's mutant addresses and the previous run's refs), emit the status transitions, the
 * newly-introduced mutants, and the removed mutants — or a re-baseline when the config changed. A
 * config change is never diffed as status transitions; it is a re-baseline carrying the reason,
 * because comparing across a config change is worthless.
 */
public final class TransitionComputation {

    private TransitionComputation() {}

    public static RunDelta compute(
            String previousConfigHash,
            String currentConfigHash,
            Map<MutantKey, MutantResult> previous,
            Map<MutantKey, MutantResult> current,
            Map<MutantKey, MutantAddress> addresses,
            Map<MutantKey, MutantRef> previousRefs) {
        if (!Objects.equals(previousConfigHash, currentConfigHash)) {
            return RunDelta.rebaseline(
                    previousConfigHash == null
                            ? "first run (no prior baseline)"
                            : "config changed: " + previousConfigHash + " -> " + currentConfigHash,
                    refs(current, addresses));
        }

        List<Transition> transitions = new ArrayList<>();
        List<IntroducedMutant> newMutants = new ArrayList<>();
        List<RemovedMutant> removed = new ArrayList<>();
        for (Map.Entry<MutantKey, MutantResult> entry : current.entrySet()) {
            MutantKey key = entry.getKey();
            MutantResult curr = entry.getValue();
            MutantResult prev = previous.get(key);
            if (prev == null) {
                newMutants.add(IntroducedMutant.of(ref(key, addresses), curr));
            } else if (prev.getStatus() != curr.getStatus()
                    || prev.getLevel() != curr.getLevel()
                    || prev.getAcknowledged() != curr.getAcknowledged()
                    || (curr.getStatus() == MutantStatus.KILLED
                            && !Objects.equals(prev.killingTest(), curr.killingTest()))) {
                // A level or acknowledged change alone (same status, different @Stake or
                // @Survivable) is a transition too: the reconstructed snapshot must exclude IGNORABLE
                // and acknowledged results exactly as the live run did.
                transitions.add(
                        Transition.of(
                                prev.getStatus(), curr.getStatus(), ref(key, addresses),
                                curr.killingTest(), curr.getLevel(), curr.getAcknowledged()));
            }
            // else: unchanged status, level, acknowledged and killing test — no transition.
        }
        for (Map.Entry<MutantKey, MutantResult> entry : previous.entrySet()) {
            if (!current.containsKey(entry.getKey())) {
                MutantRef priorRef = Objects.requireNonNull(
                        previousRefs.get(entry.getKey()),
                        "no prior ref for removed mutant " + entry.getKey());
                removed.add(RemovedMutant.of(priorRef, entry.getValue()));
            }
        }
        return RunDelta.delta(transitions, newMutants, removed);
    }

    /** A mutant's key plus its address; a current mutant without an address is a precondition breach. */
    private static MutantRef ref(MutantKey key, Map<MutantKey, MutantAddress> addresses) {
        return MutantRef.of(key, Objects.requireNonNull(addresses.get(key)));
    }

    private static List<IntroducedMutant> refs(
            Map<MutantKey, MutantResult> results, Map<MutantKey, MutantAddress> addresses) {
        List<IntroducedMutant> refs = new ArrayList<>(results.size());
        for (Map.Entry<MutantKey, MutantResult> entry : results.entrySet()) {
            refs.add(IntroducedMutant.of(ref(entry.getKey(), addresses), entry.getValue()));
        }
        return refs;
    }
}

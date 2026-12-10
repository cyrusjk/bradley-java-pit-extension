/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import bradley.pit.stake.StakeResolver;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Collects a PIT run's results into Bradley's {@code Map<MutantKey, MutantResult>}. The keyer is the
 * only place the collector learns a mutant's identity, so it is source-agnostic. The stake reader
 * maps a killing/covering test identifier to its {@code @Stake} significance (contract P7.1).
 */
public final class ResultCollector implements MutationResultListener {

    private final Function<MutationDetails, MutantKey> keyer;
    private final Function<String, Stake> stakeReader;
    private final Map<MutantKey, MutantResult> results = new LinkedHashMap<>();
    private final List<MutationFinding> findings = new ArrayList<>();

    public ResultCollector(Function<MutationDetails, MutantKey> keyer) {
        this(keyer, testIdentifier -> Stake.normal());
    }

    public ResultCollector(
            Function<MutationDetails, MutantKey> keyer, Function<String, Stake> stakeReader) {
        this.keyer = keyer;
        this.stakeReader = stakeReader;
    }

    @Override
    public void runStart() {
        results.clear();
        findings.clear();
    }

    @Override
    public void handleMutationResult(ClassMutationResults classResults) {
        for (MutationResult result : classResults.getMutations()) {
            MutationDetails details = result.getDetails();
            MutantKey key = keyer.apply(details);
            MutantStatus status = statusOf(result.getStatus());
            String killingTest = result.getKillingTest().orElse(null);
            Stake stake = stakeOf(result, status, key);
            results.put(key, MutantResult.of(status, killingTest, stake.level()));
            findings.add(MutationFinding.of(
                    key, details.getFilename(), details.getLineNumber(), status, details.getDescription(), stake));
        }
    }

    private Stake stakeOf(MutationResult result, MutantStatus status, MutantKey key) {
        List<String> owning;
        if (status == MutantStatus.KILLED) {
            owning = result.getKillingTest().map(List::of).orElseGet(List::of);
        } else if (status == MutantStatus.SURVIVED) {
            owning = result.getCoveringTests();
        } else {
            owning = List.of();
        }
        List<Stake> stakes = new ArrayList<>(owning.size());
        for (String identifier : owning) {
            stakes.add(stakeReader.apply(identifier));
        }
        return StakeResolver.resolve(stakes, key.operatorId());
    }

    @Override
    public void runEnd() {
        // The map is complete once handleMutationResult has seen every class.
    }

    public Map<MutantKey, MutantResult> results() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(results));
    }

    /** Every mutant seen, in insertion order, for the report writer (killed mutants included). */
    public List<MutationFinding> findings() {
        return Collections.unmodifiableList(new ArrayList<>(findings));
    }

    /**
     * The mutation score ({@code KILLED / (KILLED + SURVIVED)}), excluding findings whose stake level
     * is {@code IGNORABLE} (contract P7.1 O8). Broken statuses are excluded by the formula itself.
     */
    public double score() {
        int killed = 0;
        int survived = 0;
        for (MutationFinding finding : findings) {
            if (!StakeResolver.countedInStats(finding.stake().level())) {
                continue;
            }
            if (finding.status() == MutantStatus.KILLED) {
                killed++;
            } else if (finding.status() == MutantStatus.SURVIVED) {
                survived++;
            }
        }
        int denominator = killed + survived;
        return denominator == 0 ? 0.0 : (double) killed / denominator;
    }

    public static MutantStatus statusOf(DetectionStatus status) {
        switch (status) {
            case KILLED:
                return MutantStatus.KILLED;
            case SURVIVED:
                return MutantStatus.SURVIVED;
            case TIMED_OUT:
                return MutantStatus.TIMED_OUT;
            case NON_VIABLE:
                return MutantStatus.NON_VIABLE;
            case MEMORY_ERROR:
                return MutantStatus.MEMORY_ERROR;
            case RUN_ERROR:
                return MutantStatus.RUN_ERROR;
            case NO_COVERAGE:
                return MutantStatus.NO_COVERAGE;
            case EQUIVALENT:
                // PIT detected the mutant as behaviorally equivalent: it is a proven no-op, not a
                // missed test, so it must not read as a SURVIVED (which would deflate the score).
                return MutantStatus.EQUIVALENT;
            case NOT_STARTED:
            case STARTED:
                // The run did not reach a verdict for this mutant.
                return MutantStatus.RUN_ERROR;
        }
        throw new AssertionError("unreachable: " + status);
    }
}

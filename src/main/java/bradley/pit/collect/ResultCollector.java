/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.AccessPathResolver;
import bradley.pit.annotation.AnnotationCoordinator;
import bradley.pit.annotation.Disposition;
import bradley.pit.domain.DomainEffect;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.ExclusionRecord;
import bradley.pit.report.MutationFinding;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Collects a PIT run's results into Bradley's {@code Map<MutantKey, MutantResult>}. The keyer is the
 * only place the collector learns a mutant's identity, so it is source-agnostic. The annotation
 * coordinator resolves each result's owning tests' declarations into a disposition — the stake for
 * the finding (contract P7.1), and (later) the survivable acknowledgement — while the name
 * validator checks each owning test's annotation names at result time. The addresser resolves each
 * mutant's navigable address, so the delta log can reference a mutant by key and location (P4.1).
 * The glob exclusions (contract P3.5) divert matching mutants before keying: they enter no
 * findings, no results and no addresses, and are recorded as exclusion records instead — the
 * reason (which pattern matched) travels with them.
 *
 * <p>Contract P8.6 adds the access-path facts to each finding: when a resolver is supplied, every
 * finding carries the inferred type role, the operator's matrix column, the decided policy, its
 * recorded reason and the state's read fact. Without a resolver the finding carries no access-path
 * facts — the pre-P8.6 shape.
 */
public final class ResultCollector implements MutationResultListener {

    private final Function<MutationDetails, MutantKey> keyer;
    private final AnnotationCoordinator coordinator;
    private final Function<List<MutationDetails>, Map<MutationDetails, MutantAddress>> addresser;
    private final Consumer<String> nameValidator;
    private final GlobExclusions exclusions;
    private final @Nullable AccessPathResolver accessPath;
    private final Map<MutantKey, MutantResult> results = new LinkedHashMap<>();
    private final Map<MutantKey, MutantAddress> addresses = new LinkedHashMap<>();
    private final List<MutationFinding> findings = new ArrayList<>();
    private final List<ExclusionRecord> excluded = new ArrayList<>();

    public ResultCollector(Function<MutationDetails, MutantKey> keyer) {
        this(keyer, AnnotationCoordinator.empty(), testIdentifier -> {},
                mutants -> Collections.emptyMap());
    }

    public ResultCollector(
            Function<MutationDetails, MutantKey> keyer, AnnotationCoordinator coordinator) {
        this(keyer, coordinator, testIdentifier -> {}, mutants -> Collections.emptyMap());
    }

    public ResultCollector(
            Function<MutationDetails, MutantKey> keyer,
            AnnotationCoordinator coordinator,
            Consumer<String> nameValidator,
            Function<List<MutationDetails>, Map<MutationDetails, MutantAddress>> addresser) {
        this(keyer, coordinator, nameValidator, addresser, GlobExclusions.none());
    }

    public ResultCollector(
            Function<MutationDetails, MutantKey> keyer,
            AnnotationCoordinator coordinator,
            Consumer<String> nameValidator,
            Function<List<MutationDetails>, Map<MutationDetails, MutantAddress>> addresser,
            GlobExclusions exclusions) {
        this(keyer, coordinator, nameValidator, addresser, exclusions, null);
    }

    public ResultCollector(
            Function<MutationDetails, MutantKey> keyer,
            AnnotationCoordinator coordinator,
            Consumer<String> nameValidator,
            Function<List<MutationDetails>, Map<MutationDetails, MutantAddress>> addresser,
            GlobExclusions exclusions,
            @Nullable AccessPathResolver accessPath) {
        this.keyer = keyer;
        this.coordinator = coordinator;
        this.nameValidator = nameValidator;
        this.addresser = addresser;
        this.exclusions = exclusions;
        this.accessPath = accessPath;
    }

    @Override
    public void runStart() {
        results.clear();
        addresses.clear();
        findings.clear();
        excluded.clear();
    }

    @Override
    public void handleMutationResult(ClassMutationResults classResults) {
        List<MutationResult> mutations = new ArrayList<>(classResults.getMutations());
        // The class's test context (P7.3 Amendment 2): the union of covering tests across the
        // class's mutants. A NO_COVERAGE mutant's own covering set is empty, but its siblings'
        // covering tests are the tests that exercise this class — an untested block in a tested
        // class belongs to that class's domains.
        Set<String> classTests = new LinkedHashSet<>();
        for (MutationResult result : mutations) {
            classTests.addAll(result.getCoveringTests());
        }
        List<MutationDetails> details = new ArrayList<>();
        for (MutationResult result : mutations) {
            details.add(result.getDetails());
        }
        Map<MutationDetails, MutantAddress> addressByDetails = addresser.apply(details);
        for (MutationResult result : mutations) {
            MutationDetails mutationDetails = result.getDetails();
            String className = mutationDetails.getClassName().asJavaName();
            String methodName = mutationDetails.getMethod();
            String matchedPattern = exclusions.match(className, methodName);
            if (null != matchedPattern) {
                // The exclusion diverts the mutant before keying (contract P3.5): it enters no
                // findings, no results, no addresses — the record carries the reason, and the
                // status it carried, so over-matching is visible rather than silent.
                excluded.add(ExclusionRecord.of(matchedPattern, className, methodName,
                        mutationDetails.getMutator(), statusOf(result.getStatus())));
                continue;
            }
            MutantKey key = keyer.apply(mutationDetails);
            MutantStatus status = statusOf(result.getStatus());
            String killingTest = result.getKillingTest().orElse(null);
            Disposition disposition = dispositionOf(result, status, key, classTests);
            List<Stake> stakes = disposition.of(Stake.class);
            Stake stake = stakes.isEmpty() ? Stake.normal() : stakes.get(0);
            List<SurvivableAcknowledgement> acknowledgements =
                    disposition.of(SurvivableAcknowledgement.class);
            SurvivableAcknowledgement acknowledgement =
                    acknowledgements.isEmpty() ? null : acknowledgements.get(0);
            boolean acknowledged = null != acknowledgement;
            Set<String> domains = new LinkedHashSet<>();
            for (DomainEffect effect : disposition.of(DomainEffect.class)) {
                domains.addAll(effect.getDomains());
            }
            results.put(key, MutantResult.of(status, killingTest, stake.getLevel(), acknowledged));
            MutantAddress address = addressByDetails.get(mutationDetails);
            if (address != null) {
                addresses.put(key, address);
            }
            AccessPathDecision accessPathDecision = null == accessPath
                    ? null
                    : accessPath.decide(
                            className, mutationDetails.getMutator(),
                            mutationDetails.getDescription());
            findings.add(MutationFinding.of(
                    key, mutationDetails.getFilename(), mutationDetails.getLineNumber(),
                    status, mutationDetails.getDescription(), stake, domains, acknowledgement,
                    accessPathDecision));
        }
    }

    private Disposition dispositionOf(MutationResult result, MutantStatus status, MutantKey key,
            Set<String> classTests) {
        List<String> owning;
        if (status == MutantStatus.KILLED) {
            owning = result.getKillingTest().map(List::of).orElseGet(List::of);
        } else {
            // Every non-killed status is owned by the tests the mutant was run against: a
            // survivor's covering tests, and the tests PIT assigned to a timed-out or broken
            // mutant — those statuses are marked process-wide from the exit code and carry the
            // assigned tests in the covering slot (P7.3 Amendment 1). A NO_COVERAGE mutant's
            // covering set is empty; its owning set falls back to the class's test context
            // (P7.3 Amendment 2), and an empty class context leaves it ungrouped.
            owning = result.getCoveringTests();
            if (owning.isEmpty() && status == MutantStatus.NO_COVERAGE) {
                owning = List.copyOf(classTests);
            }
        }
        for (String identifier : owning) {
            nameValidator.accept(identifier);
        }
        return coordinator.resolve(owning, key.getOperatorId());
    }

    @Override
    public void runEnd() {
        // The map is complete once handleMutationResult has seen every class.
    }

    public Map<MutantKey, MutantResult> getResults() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(results));
    }

    /** Key → navigable address for every mutant whose address was resolved. */
    public Map<MutantKey, MutantAddress> getAddresses() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(addresses));
    }

    /** Every mutant seen, in insertion order, for the report writer (killed mutants included). */
    public List<MutationFinding> getFindings() {
        return Collections.unmodifiableList(new ArrayList<>(findings));
    }

    /**
     * Every excluded mutant, in discovery order — the reason (which pattern matched) and the
     * target it carries (contract P3.5). Excluded mutants are absent from {@link #getFindings()}
     * and {@link #getResults()}: the exclusion diverts them from every derived record.
     */
    public List<ExclusionRecord> getExclusions() {
        return Collections.unmodifiableList(new ArrayList<>(excluded));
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

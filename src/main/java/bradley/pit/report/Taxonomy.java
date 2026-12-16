/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.OperatorRole;
import bradley.pit.history.MutantStatus;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The reporting taxonomy (DESIGN.md §5, contract P8.6): the four classes of a non-killed result —
 * SURVIVED (test gap), UNFALSIFIABLE (reflectively accessed; not assertable in a unit test),
 * INEFFECTIVE (equivalent by construction, C5 delta equality) and DEAD (nothing reads this state
 * at all) — derived downstream from the finding's result status and its access-path facts, never
 * stored as a {@link MutantStatus} value. A non-survivor has no taxonomy classification.
 */
public enum Taxonomy {

    /** A surviving mutant with no equivalent-by-construction or reflective explanation. */
    SURVIVED("write a test"),
    /** Reflectively accessed or generated state; not assertable in a unit test. */
    UNFALSIFIABLE("none — not assertable in a unit test"),
    /** Equivalent by construction: its delta duplicates another finding's in the same method. */
    INEFFECTIVE("none, or mark equivalent"),
    /** Nothing reads the mutated state. */
    DEAD("delete the code");

    private final String reviewerAction;

    Taxonomy(String reviewerAction) {
        this.reviewerAction = reviewerAction;
    }

    /**
     * The reviewer's action for the classification (DESIGN.md §5 table).
     *
     * @return the reviewer action
     */
    public String reviewerAction() {
        return reviewerAction;
    }

    /**
     * Classifies a finding: {@code null} for a non-survivor; otherwise INEFFECTIVE when its
     * delta signature duplicates another finding's in the same method (C5 delta equality),
     * UNFALSIFIABLE when the matrix suppressed or relocated the mutant (reflective or
     * generated access), DEAD when a field-write mutant on a mutating policy has a state no
     * analysed class reads, and SURVIVED — a test gap — for the rest.
     *
     * @param finding the finding to classify
     * @param duplicateDeltaSignatures keys from {@link #duplicateDeltaSignatures}
     * @return the classification, or {@code null} for a non-survivor
     */
    public static @Nullable Taxonomy classify(
            MutationFinding finding, Set<String> duplicateDeltaSignatures) {
        if (finding.getStatus() != MutantStatus.SURVIVED) {
            return null;
        }
        if (duplicateDeltaSignatures.contains(signatureKey(finding))) {
            return INEFFECTIVE;
        }
        AccessPathDecision decision = finding.getAccessPath();
        if (null != decision) {
            if (decision.getPolicy() == ApplicabilityPolicy.SUPPRESS
                    || decision.getPolicy() == ApplicabilityPolicy.RELOCATE) {
                return UNFALSIFIABLE;
            }
            if (decision.getOperatorRole() == OperatorRole.FIELD_WRITE && !decision.isStateRead()) {
                return DEAD;
            }
        }
        return SURVIVED;
    }

    /**
     * The reviewer action for a finding (contract R2): the §5 action of its taxonomy
     * classification, or — for a finding the taxonomy does not classify (a non-survivor or an
     * absent classification) — the safe SURVIVED action with a reason naming its status.
     *
     * @param finding the finding to advise on
     * @param duplicateDeltaSignatures keys from {@link #duplicateDeltaSignatures}
     * @return the action and the reason that selected it
     */
    public static Remediation remediation(
            MutationFinding finding, Set<String> duplicateDeltaSignatures) {
        Taxonomy taxonomy = classify(finding, duplicateDeltaSignatures);
        if (null != taxonomy) {
            return new Remediation(taxonomy.reviewerAction(), "taxonomy " + taxonomy.name());
        }
        return new Remediation(SURVIVED.reviewerAction(),
                "no taxonomy classification for status " + finding.getStatus().name()
                        + ": default to the safe action");
    }

    /**
     * The signature keys carried by more than one finding: a key is the method content hash and
     * the delta signature — two mutants in the same method with the same delta are equivalent by
     * construction (C5 delta equality).
     *
     * @param findings the run's findings
     * @return the duplicated signature keys
     */
    public static Set<String> duplicateDeltaSignatures(Collection<MutationFinding> findings) {
        Set<String> seen = new HashSet<>();
        Set<String> duplicates = new HashSet<>();
        for (MutationFinding finding : findings) {
            String key = signatureKey(finding);
            if (!seen.add(key)) {
                duplicates.add(key);
            }
        }
        return duplicates;
    }

    private static String signatureKey(MutationFinding finding) {
        return finding.getKey().getMethodContentHash() + "\u0000"
                + finding.getKey().getDeltaSignature();
    }
}

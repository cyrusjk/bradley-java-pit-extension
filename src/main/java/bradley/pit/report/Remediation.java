/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

/**
 * The reviewer action for one mutant finding (contract R2): the DESIGN.md §5 action derived from
 * the finding's status and access-path classification, and the reason that selected it — the
 * taxonomy classification, or the status a defaulted (unclassified) finding names. Both non-empty.
 */
public final class Remediation {

    private final String action;
    private final String reason;

    /**
     * Composes a remediation from its reviewer action and the reason that selected it.
     *
     * @param action the reviewer action
     * @param reason why that action was selected
     */
    public Remediation(String action, String reason) {
        this.action = action;
        this.reason = reason;
    }

    /**
     * The reviewer action (e.g. {@code write a test}).
     *
     * @return the reviewer action
     */
    public String getAction() {
        return action;
    }

    /**
     * Why that action was selected (the taxonomy class or the defaulted status).
     *
     * @return the reason
     */
    public String getReason() {
        return reason;
    }
}

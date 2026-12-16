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

    public Remediation(String action, String reason) {
        this.action = action;
        this.reason = reason;
    }

    public String getAction() {
        return action;
    }

    public String getReason() {
        return reason;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

/** A mutant's position relative to the baseline file, matching SARIF's baselineState vocabulary. */
public enum BaselineState {
    /** Present now, absent from the baseline. */
    NEW,
    /** Present in both with the same status. */
    UNCHANGED,
    /** Present in both with a different status (direction is the caller's concern). */
    UPDATED,
    /** In the baseline, no longer present. */
    ABSENT
}

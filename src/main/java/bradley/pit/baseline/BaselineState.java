/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.baseline;

/** A mutant's position relative to the baseline file, matching SARIF's baselineState vocabulary. */
public enum BaselineState {
    NEW,
    UNCHANGED,
    UPDATED,
    ABSENT
}

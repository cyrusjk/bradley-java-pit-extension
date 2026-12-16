/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

/** The applicability matrix's three policies (DESIGN.md §5, contract P8.6). */
public enum ApplicabilityPolicy {
    /** Keep the mutant, with the recorded reason. */
    MUTATE,
    /** Drop the mutant, recording the reason. */
    SUPPRESS,
    /** Move the mutant to a generating annotation (or drop it with a reason when none exists). */
    RELOCATE
}

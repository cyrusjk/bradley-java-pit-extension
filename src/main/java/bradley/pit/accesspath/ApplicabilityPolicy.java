/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

/** The applicability matrix's three policies (DESIGN.md §5, contract P8.6). */
public enum ApplicabilityPolicy {
    MUTATE,
    SUPPRESS,
    RELOCATE
}

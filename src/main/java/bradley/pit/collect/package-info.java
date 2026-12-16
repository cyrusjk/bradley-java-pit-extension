/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * Result collection and exclusion filtering: converts PIT results into Bradley findings, applies
 * glob exclusions (recording every excluded mutant and the matching pattern), and computes the
 * disposition for the report.
 */
package bradley.pit.collect;

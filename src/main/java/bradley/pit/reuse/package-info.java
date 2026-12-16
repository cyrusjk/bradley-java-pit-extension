/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * Incremental mutant reuse: PIT's {@code History}/{@code HistoryFactory} SPI implementation
 * ({@code ReuseHistoryFactory}) skips mutants whose content-addressed key, dependency closure,
 * test fingerprints and coverage fingerprint are unchanged since the baseline. Reuse is an
 * optimisation: an absent or malformed prior degrades to running everything.
 */
package bradley.pit.reuse;

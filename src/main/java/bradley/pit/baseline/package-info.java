/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The baseline snapshot (P6.3): the prior run's mutant results and per-class coverage
 * fingerprints, persisted as JSONL and read back by the reuse engine; plus the baseline diff and
 * ratchet gate that classify each mutant as new, unchanged, updated or absent.
 */
package bradley.pit.baseline;

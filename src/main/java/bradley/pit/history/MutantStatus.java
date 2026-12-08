/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

/**
 * The full mutant-status vocabulary, shared by the storage and computation layers. Every status is
 * first-class: a change from any of these to any other is a transition worth recording.
 */
public enum MutantStatus {
    KILLED,
    SURVIVED,
    EQUIVALENT,
    NO_COVERAGE,
    TIMED_OUT,
    MEMORY_ERROR,
    NON_VIABLE,
    RUN_ERROR,
    UNSTABLE_KILL
}

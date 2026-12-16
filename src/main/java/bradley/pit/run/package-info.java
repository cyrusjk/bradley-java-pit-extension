/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The run entry point: {@code CollectorListenerFactory} is the PIT {@code
 * MutationResultListenerFactory} behind the {@code bradley(...)} feature. It collects results,
 * resolves annotations, writes the baseline/findings/HTML/SARIF outputs and the explain trace,
 * and reads class bytes from the run's classpath.
 */
package bradley.pit.run;

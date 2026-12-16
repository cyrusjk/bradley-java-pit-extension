/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The test-side annotations a project places on its test packages, classes and methods:
 * {@code @Stake} (significance), {@code @Survivable} (acknowledged mutations), {@code @Domain}
 * (capability grouping) and {@code @Mutate} (experimental operator narrowing/widening), with the
 * supporting enums {@code StakeLevel} and {@code MutateScope}.
 *
 * <p>Usage: annotate the test element the mutations are judged by, then run PIT with Bradley's
 * report listener enabled. All annotations are {@code CLASS}-retention and test-code only —
 * production classes never depend on them. Config overrides annotations, which override defaults.
 */
package bradley.annotations;

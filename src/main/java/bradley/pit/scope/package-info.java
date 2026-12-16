/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The {@code @Mutate} operator scope (contract P7.4, experimental): a PIT {@code
 * MutationInterceptorFactory} behind the {@code bradley-scope} feature resolves each mutant's
 * covering tests' declarations and narrows or widens the operators applied to the covered code.
 * Overlapping policies combine by union; a declaration that resolves to nothing is inert.
 */
package bradley.pit.scope;

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * Mutant identity (C3): the {@link bradley.pit.identity.MutantAddress} that locates a mutant for a
 * human, and the {@link bradley.pit.identity.MutantKey} that makes it the same mutant across runs
 * and refactors. The address is allowed to move on a refactor; the key is content-addressed and
 * rename-stable.
 */
@org.jspecify.annotations.NullMarked
package bradley.pit.identity;

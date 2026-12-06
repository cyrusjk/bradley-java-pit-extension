/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

/**
 * An operator that declares its intent explicitly. Operators that do not implement this are
 * {@link MutatorIntent#DEFECT_FINDING}; only the non-default intent is declared, so a new
 * screening-style operator opts in rather than silently inheriting a wrong default.
 */
@SuppressWarnings("PMD.ImplicitFunctionalInterface") // an attribute contract, not a lambda target
public interface IntentAware {

    MutatorIntent intent();
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

/** Decides whether a call site is a mutation target, from its opcode, owner, name and descriptor. */
@FunctionalInterface
public interface CallMatcher {

    boolean matches(int opcode, String owner, String name, String desc, boolean itf);
}

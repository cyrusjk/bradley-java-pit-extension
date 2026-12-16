/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

/**
 * Decides whether a call site is a mutation target, from its opcode, owner, name and descriptor.
 */
@FunctionalInterface
public interface CallMatcher {

    /**
     * Whether the call site is a target.
     *
     * @param opcode the JVM invoke opcode
     * @param owner the call's owner type (internal name)
     * @param name the method name
     * @param desc the method descriptor
     * @param itf whether the call is through an interface
     * @return whether the call site matches
     */
    boolean matches(int opcode, String owner, String name, String desc, boolean itf);
}

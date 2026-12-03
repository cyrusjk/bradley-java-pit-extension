/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.core;

/**
 * Assignability, asked of someone who can resolve classes.
 *
 * <p>This interface is why {@code core} stays PIT-free: an operator needs to know whether
 * {@code ArrayList} is assignable to {@code List}, but resolving that requires a class source that
 * only the adapter has. Tests supply their own answer and never load a class file.
 */
public interface TypeHierarchy {

    /**
     * @param from erased internal name of the value's type, e.g. {@code java/util/ArrayList}
     * @param to   erased internal name of the expected type, e.g. {@code java/util/List}
     */
    boolean isAssignable(String from, String to);

    /** Assignable only to itself or {@code java/lang/Object}. Useful for tests; not for analysis. */
    static TypeHierarchy identity() {
        return (from, to) -> from.equals(to) || "java/lang/Object".equals(to);
    }
}

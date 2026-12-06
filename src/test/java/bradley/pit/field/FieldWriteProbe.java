/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

/**
 * Counts evaluations of a side-effecting value expression. Public and in its own file on purpose: a
 * mutant is defined in a child class loader, so the counter must live on a class the child loader
 * delegates to the parent, or the mutant would touch a different copy than the test reads.
 */
public final class FieldWriteProbe {

    public static int calls;

    private FieldWriteProbe() {
    }
}

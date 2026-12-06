/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

/**
 * A chained assignment ({@code this.x = this.y = v}): javac shares the one value across both writes
 * with a {@code DUP_X1}/{@code DUP2_X1}. Public and in its own file so both the swap and the strict
 * tests can drive it without an auxiliary-class warning.
 */
public final class ChainedFixture {

    private int x;
    private int y;

    int run() {
        x = y = 5;
        return x + y;
    }
}

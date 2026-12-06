/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.field;

/**
 * A field write whose value expression is a side-effecting call ({@code this.x = bump()}). Public and in
 * its own file so both the swap and the strict tests can drive the same fixture without an auxiliary-class
 * warning; the side-effect counter lives on {@link FieldWriteProbe}, shared across child class loaders.
 */
public final class SideEffectFixture {

    private int x = 1;

    int run() {
        FieldWriteProbe.calls = 0;
        x = bump();
        return x;
    }

    static int bump() {
        FieldWriteProbe.calls++;
        return 10;
    }
}

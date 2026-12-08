package swapc;

import java.util.Objects;

/**
 * SWAP_PARAMS skips commutative callees (Math.max, Math.min, Objects.equals) — swapping their
 * operands is an equivalent mutant — but still mutates an order-observable call.
 */
public final class Commutative {

    private Commutative() {}

    public static int max(final int a, final int b) {
        return Math.max(a, b);
    }

    public static int min(final int a, final int b) {
        return Math.min(a, b);
    }

    public static boolean eq(final Object a, final Object b) {
        return Objects.equals(a, b);
    }

    public static String joined() {
        return combine("first", "second");
    }

    static String combine(final String a, final String b) {
        return a + "-" + b;
    }
}

package ops;

/** A call whose last two arguments are same-typed and order-observable, so SWAP_PARAMS mutates it. */
public final class Order {

    private Order() {
    }

    public static String joined() {
        return combine("first", "second");
    }

    static String combine(final String a, final String b) {
        return a + "-" + b;
    }
}

package ops;

import java.util.stream.Stream;

/** A Stream.allMatch whose quantifier can flip, so SWAP_ALL_MATCH mutates it. */
public final class Order {

    private Order() {
    }

    public static boolean allSmall() {
        return Stream.of(1, 2, 3).allMatch(v -> v < 3);
    }
}

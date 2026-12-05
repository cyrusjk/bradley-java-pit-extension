package pred;

import java.util.function.Predicate;

/** Predicate combinators exercised so each of the five P2.8 operators mutates a site. */
public final class Combine {

    private Combine() {
    }

    public static boolean negated(int v) {
        return isEven().negate().test(v);
    }

    public static boolean staticallyNot(int v) {
        return Predicate.not(isEven()).test(v);
    }

    public static boolean both(int v) {
        return positive().and(isEven()).test(v);
    }

    public static boolean either(int v) {
        return positive().or(isEven()).test(v);
    }

    private static Predicate<Integer> isEven() {
        return v -> v % 2 == 0;
    }

    private static Predicate<Integer> positive() {
        return v -> v > 0;
    }
}

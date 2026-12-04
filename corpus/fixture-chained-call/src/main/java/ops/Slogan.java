package ops;

/** A {@code StringBuilder.append} chain: append is owner-typed, so REMOVE_CHAINED_CALL removes it. */
public final class Slogan {

    private Slogan() {
    }

    public static String build() {
        return new StringBuilder("a").append("b").toString();
    }
}

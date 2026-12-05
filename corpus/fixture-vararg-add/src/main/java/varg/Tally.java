package varg;

/** Trailing inline-array literal shapes for the argument-count family: the corpus baseline. */
public final class Tally {

    private Tally() {
    }

    public static int strings() {
        return sink("a", "b", "c");
    }

    public static int ints() {
        return sum(1, 2, 3);
    }

    public static int explicit() {
        return sink(new String[] {"a", "b"});
    }

    public static int scalar() {
        return plain("x");
    }

    public static int byReference() {
        final String[] pre = {"a", "b"};
        return sink(pre);
    }

    static int sink(final String... args) {
        return args.length;
    }

    static int sum(final int... xs) {
        int total = 0;
        for (final int x : xs) {
            total += x;
        }
        return total;
    }

    static int plain(final String s) {
        return s.length();
    }
}

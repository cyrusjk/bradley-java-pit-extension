package fstrict;

/** A non-static field write whose value is a side-effecting call, for the strict form (value not evaluated). */
public final class StrictStore {

    private int value;
    private static int calls;

    public int set(final int n) {
        value = bump(n);
        return value;
    }

    static int bump(final int n) {
        calls++;
        return n;
    }
}

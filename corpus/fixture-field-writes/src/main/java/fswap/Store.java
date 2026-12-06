package fswap;

/** Non-static field writes for the swap form (value and target still evaluated): the corpus baseline. */
public final class Store {

    private int value;
    private long big;

    public int setInt(final int n) {
        value = n;
        return value;
    }

    public long setLong(final long n) {
        big = n;
        return big;
    }
}

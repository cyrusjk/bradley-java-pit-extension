package fswpd;

/**
 * Default-value field writes (0, 0L, false, null) are equivalent mutants — removing the write
 * leaves the field at the value it already holds — so they must not be emitted. A non-default
 * write is a real mutant and must still be.
 */
public final class Store {

    int count;
    long big;
    boolean flag;
    String name;

    /** Reset: every write stores the field type's default, so none of them is a mutation. */
    public void reset() {
        count = 0;
        big = 0L;
        flag = false;
        name = null;
    }

    /** A real write: removing it would leave the prior value observable. */
    public void setCount(final int n) {
        count = n;
    }
}

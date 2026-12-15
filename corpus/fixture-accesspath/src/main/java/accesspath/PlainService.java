package accesspath;

/** P8.6 fixture: an unmarked type whose field is read directly in its own bytecode — plain service. */
public final class PlainService {

    private int count;

    public void setCount(int count) {
        this.count = count;
    }

    public int value() {
        return count + 1;
    }

    /** Exercised by a test that asserts nothing: the SURVIVED (test gap) case. */
    public int untested() {
        return 7;
    }
}

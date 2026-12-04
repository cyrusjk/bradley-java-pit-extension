package removal;

import java.util.List;

/** A {@code skip} whose long argument strict removal deletes. */
public final class StrictSkip {

    private StrictSkip() {
    }

    public static long skippedCount(final List<Integer> xs) {
        return xs.stream().skip(2).count();
    }
}

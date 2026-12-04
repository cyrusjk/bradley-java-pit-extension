package removal;

import java.util.List;

/** A {@code limit} whose long argument strict removal deletes. */
public final class StrictLimit {

    private StrictLimit() {
    }

    public static long limitedCount(final List<Integer> xs) {
        return xs.stream().limit(2).count();
    }
}

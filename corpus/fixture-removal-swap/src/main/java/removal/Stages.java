package removal;

import java.util.List;

/** Four stages whose removal is each observable in the output. */
public final class Stages {

    private Stages() {
    }

    public static List<Integer> sortedOnes(final List<Integer> xs) {
        return xs.stream().sorted().toList();
    }

    public static long distinctCount(final List<Integer> xs) {
        return xs.stream().distinct().count();
    }

    public static long limitedCount(final List<Integer> xs) {
        return xs.stream().limit(2).count();
    }

    public static long skippedCount(final List<Integer> xs) {
        return xs.stream().skip(2).count();
    }
}

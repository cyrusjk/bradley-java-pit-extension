package removal;

import java.util.Comparator;
import java.util.List;

/** A one-argument {@code sorted} whose comparator expression strict removal deletes. */
public final class StrictSorted {

    private StrictSorted() {
    }

    public static List<Integer> sortedDesc(final List<Integer> xs) {
        return xs.stream().sorted(Comparator.reverseOrder()).toList();
    }
}

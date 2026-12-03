package ops;

import java.util.List;

/** A filter whose removal is observable: the stage selects the names longer than three letters. */
public final class Names {

    private Names() {
    }

    public static long countLong(final List<String> names) {
        return names.stream().filter(n -> n.length() > 3).count();
    }

    public static List<String> longOnes(final List<String> names) {
        return names.stream().filter(n -> n.length() > 3).toList();
    }
}

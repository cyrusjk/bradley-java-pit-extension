package extreme;

import java.util.List;

/** A fixture exercising every slice of the extreme-mutation lattice: one method per slice. */
public final class Extremes {

    static int seen;

    private Extremes() {
    }

    public static int count() {
        return 42;
    }

    public static long total() {
        return 7L;
    }

    public static boolean ready() {
        return true;
    }

    public static String label() {
        return "hello";
    }

    public static List<String> names() {
        return List.of("a", "b");
    }

    public static Extremes nothing() {
        return new Extremes();
    }

    public static void reset() {
        seen = 1;
    }
}

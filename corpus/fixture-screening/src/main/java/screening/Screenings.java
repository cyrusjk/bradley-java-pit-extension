package screening;

import java.util.List;

/** A fixture exercising every slice of the screening-mutation lattice: one method per slice. */
public final class Screenings {

    static int seen;

    private Screenings() {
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

    public static Screenings nothing() {
        return new Screenings();
    }

    public static void reset() {
        seen = 1;
    }
}

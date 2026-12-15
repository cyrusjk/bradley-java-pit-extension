package exclusions;

/** P3.5 fixture: a second class with a method of the same simple name as Alpha#value. */
public final class Beta {

    private Beta() {
    }

    public static int value() {
        return 5;
    }
}

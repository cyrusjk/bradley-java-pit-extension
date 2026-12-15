package sarif;

/**
 * The P5.2 Amendment 2 fixture's code under test: an exact value (killed), a survivor, a scan loop
 * whose increment mutant times out, and an uncovered method (NO_COVERAGE) — four statuses in one
 * run.
 */
public final class SarifTarget {

    private SarifTarget() {
    }

    public static int exactValue() {
        return 42;
    }

    public static int plainValue() {
        return 5;
    }

    public static int scanWork(int limit) {
        int passes = 0;
        int i = 0;
        while (true) {
            if (i >= limit) {
                break;
            }
            int contribution = 0;
            for (int j = 0; j < 1000; j++) {
                contribution += j;
            }
            passes += contribution;
            i++;
        }
        return passes;
    }

    public static int uncoveredValue(int input) {
        return input * 2;
    }
}

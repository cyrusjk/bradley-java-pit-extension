package report;

/**
 * The P8.1 report fixture's code under test: an exact value (killed), an acknowledged survivor, an
 * unannotated survivor, and the scan loop whose increment mutant times out.
 */
public final class ReportTarget {

    private ReportTarget() {
    }

    public static int exactValue() {
        return 42;
    }

    public static int acknowledgedValue() {
        return 7;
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
}

package survivable;

/** A fixture proving @Survivable exclusion end-to-end: an in-scope acknowledged survivor leaves
 *  the totals, an unlisted-operator survivor still counts, an explicitly-empty annotation is
 *  inert (counts), and an unannotated survivor counts. (Contract P7.2 Acceptance). */
public final class SurvivableTarget {

    private SurvivableTarget() {
    }

    public static int listedSurvivor() {
        return 1;
    }

    public static int unlistedSurvivor() {
        return 2;
    }

    public static int emptyAnnotationSurvivor() {
        return 3;
    }

    public static int unannotatedSurvivor() {
        return 4;
    }
}
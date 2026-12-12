package domain;

/** A fixture proving @Domain grouping end-to-end: a domain-labelled survivor, an ungrouped
 *  survivor, a method-over-class override, a package-level domain, and a per-domain threshold that
 *  fails the run. (Contract P7.3 Acceptance). */
public final class DomainTarget {

    private DomainTarget() {
    }

    public static int paymentsSurvivor() {
        return 1;
    }

    public static int criticalSurvivor() {
        return 2;
    }

    public static int ungroupedSurvivor() {
        return 3;
    }

    public static int serviceSurvivor() {
        return 4;
    }
}
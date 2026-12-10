package stake;

/** A fixture proving @Stake reaches findings end-to-end: one CRITICAL-killed, one IGNORABLE
 *  survivor, one NORMAL survivor (contract P7.1 Acceptance). */
public final class Staked {

    private Staked() {
    }

    public static int criticalValue() {
        return 42;
    }

    public static String ignorableLabel() {
        return "hello";
    }

    public static String normalLabel() {
        return "world";
    }
}

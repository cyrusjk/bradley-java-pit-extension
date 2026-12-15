package mutate;

/**
 * Fixture for contract P7.4 (experimental @Mutate operator policy): a narrowed method, a widened
 * method, an unannotated method, a method covered by two overlapping narrow tests, an uncovered
 * method, and an uncovered comparison that a class-wide widening generation must not gain mutants.
 */
public final class MutateTarget {

    private MutateTarget() {
    }

    /** Covered by a NARROW {MATH} test: MATH + SCREENING_ZERO configured, only MATH survives. */
    public static int narrowed(int x) {
        return x + 1;
    }

    /** Covered by a WIDEN {CONDITIONALS_BOUNDARY} test: the boundary mutant must be generated. */
    public static int widened(int a, int b) {
        if (a < b) {
            return 1;
        }
        return 2;
    }

    /** Covered by an unannotated test: both configured operators stay. */
    public static int unannotated(int x) {
        return x + 2;
    }

    /** Covered by two tests narrowing to disjoint sets: the union keeps both operators. */
    public static int overlap(int x) {
        return x + 3;
    }

    /** Covered by no test: its configured mutants stay (NO_COVERAGE), never narrowed away. */
    public static int uncovered(int x) {
        return x * 2;
    }

    /** Uncovered comparison: a class-wide widening must not add a CONDITIONALS_BOUNDARY mutant. */
    public static int uncoveredComparison(int a, int b) {
        if (a > b) {
            return 3;
        }
        return 4;
    }
}

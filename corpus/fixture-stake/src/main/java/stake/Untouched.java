package stake;

/** An uncovered target class: it has code lines but no test covers it, so the coverage series must
 *  emit no line for it (contract P6.6 O8 — one line per <em>covered</em> class). Returning
 *  {@code Object} maps to the screening NULL slice, which is not an active mutator for this fixture,
 *  so it contributes no mutant and leaves the mutation counts unchanged. */
public final class Untouched {

    private Untouched() {
    }

    public static Object identity(Object value) {
        return value;
    }
}

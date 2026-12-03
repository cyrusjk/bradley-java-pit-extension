package pricing;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;

/** Shapes an application has: an interface with two implementations, a join, an annotation. */
public class Pricing {

    @Retention(RetentionPolicy.CLASS)
    public @interface Tier {
        String value();
    }

    public interface Rule {
        long apply(long amount);
    }

    public static class Flat implements Rule {
        private final long off;

        public Flat(long off) {
            this.off = off;
        }

        @Override
        public long apply(long amount) {
            return amount - off;
        }
    }

    public static class Percent implements Rule {
        private final int pct;

        public Percent(int pct) {
            this.pct = pct;
        }

        @Override
        public long apply(long amount) {
            return amount - (amount * pct / 100);
        }
    }

    /** The receiver of the comparison comes from two branches: no join, no dataflow, no mutant. */
    public long best(List<Rule> rules, long amount, boolean useFirst) {
        Rule chosen = useFirst ? rules.get(0) : rules.get(1);
        return Math.max(chosen.apply(amount), 0);
    }
}

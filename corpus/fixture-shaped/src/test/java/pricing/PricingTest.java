package pricing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PricingTest {

    private final List<Pricing.Rule> rules = List.of(new Pricing.Flat(10), new Pricing.Percent(50));

    @Test
    void flatTakesAnAmountOff() {
        assertEquals(90, rules.get(0).apply(100));
    }

    @Test
    void percentTakesAPercentageOff() {
        assertEquals(50, rules.get(1).apply(100));
    }

    @Test
    void bestNeverGoesBelowZero() {
        assertEquals(0, new Pricing().best(List.of(new Pricing.Percent(50), new Pricing.Flat(10)), 5, false));
    }

    @Test
    void bestCanPickTheFirstRule() {
        assertEquals(90, new Pricing().best(rules, 100, true));
    }
}

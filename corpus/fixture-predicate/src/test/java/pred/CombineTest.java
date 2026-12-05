package pred;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CombineTest {

    @Test
    void negatedFlipsEvenToOdd() {
        assertTrue(Combine.negated(1), "1 is odd, so isEven().negate() is true");
        assertFalse(Combine.negated(2), "2 is even");
    }

    @Test
    void staticallyNotIsOdd() {
        assertTrue(Combine.staticallyNot(3), "3 is odd");
        assertFalse(Combine.staticallyNot(4), "4 is even");
    }

    @Test
    void bothRequiresPositiveAndEven() {
        assertTrue(Combine.both(2), "2 is positive and even");
        assertFalse(Combine.both(-2), "even but not positive");
        assertFalse(Combine.both(3), "positive but not even");
    }

    @Test
    void eitherAcceptsPositiveOrEven() {
        assertTrue(Combine.either(-2), "even, though not positive");
        assertTrue(Combine.either(3), "positive, though not even");
        assertFalse(Combine.either(-3), "neither positive nor even");
    }
}

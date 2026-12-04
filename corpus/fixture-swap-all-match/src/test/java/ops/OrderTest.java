package ops;

import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class OrderTest {

    @Test
    void allSmallIsFalse() {
        assertFalse(Order.allSmall(), "allMatch over a mixed predicate is false; anyMatch flips it");
    }
}

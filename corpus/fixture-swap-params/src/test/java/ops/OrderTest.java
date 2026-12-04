package ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class OrderTest {

    @Test
    void joinKeepsOrder() {
        assertEquals("first-second", Order.joined(), "the swap flips the argument order");
    }
}

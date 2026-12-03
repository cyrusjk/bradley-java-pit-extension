package shop;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BasketTest {

    @Test
    void totalsQuantityTimesPrice() {
        Basket b = new Basket();
        b.add("a", 2, 300);
        b.add("b", 1, 50);
        assertEquals(650, b.total());
    }

    @Test
    void keepsOnlyLargerQuantities() {
        Basket b = new Basket();
        b.add("a", 3, 1);
        b.add("b", 1, 1);
        assertEquals(java.util.List.of("a"), b.skusOver(1));
    }

    @Test
    void heaviestIsTheMostExpensiveLine() {
        Basket b = new Basket();
        b.add("a", 1, 5);
        b.add("b", 1, 50);
        assertEquals("b", b.heaviest().orElseThrow().sku());
    }

    @Test
    void countsTheLines() {
        Basket b = new Basket();
        b.add("a", 1, 1);
        b.add("b", 1, 1);
        assertEquals(2, b.size());
    }

    @Test
    void heaviestIsEmptyWhenNothingWasAdded() {
        assertTrue(new Basket().heaviest().isEmpty());
    }
}

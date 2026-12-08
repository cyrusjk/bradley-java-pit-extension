package fswpd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

final class StoreTest {

    @Test
    void resetClearsToDefaults() {
        Store s = new Store();
        s.setCount(5);
        s.reset();
        assertEquals(0, s.count);
        assertEquals(0L, s.big);
        assertEquals(false, s.flag);
        assertNull(s.name);
    }

    @Test
    void setCountIsObserved() {
        Store s = new Store();
        s.setCount(5);
        assertEquals(5, s.count);
    }
}

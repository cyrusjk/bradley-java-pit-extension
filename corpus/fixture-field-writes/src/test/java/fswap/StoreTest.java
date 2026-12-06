package fswap;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StoreTest {

    @Test
    void setIntStoresAndReturns() {
        final Store store = new Store();
        assertEquals(42, store.setInt(42));
    }

    @Test
    void setLongStoresAndReturns() {
        final Store store = new Store();
        assertEquals(1234567890123L, store.setLong(1234567890123L));
    }
}

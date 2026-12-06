package fstrict;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StrictStoreTest {

    @Test
    void setStoresAndReturns() {
        final StrictStore store = new StrictStore();
        assertEquals(42, store.set(42));
    }
}

package swapc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class CommutativeTest {

    @Test
    void maxIsSymmetric() {
        assertEquals(3, Commutative.max(1, 3));
        assertEquals(3, Commutative.max(3, 1));
    }

    @Test
    void minIsSymmetric() {
        assertEquals(1, Commutative.min(1, 3));
        assertEquals(1, Commutative.min(3, 1));
    }

    @Test
    void equalsIsSymmetric() {
        assertTrue(Commutative.eq("a", "a"));
        assertFalse(Commutative.eq("a", "b"));
    }

    @Test
    void joinedIsOrderObservable() {
        assertEquals("first-second", Commutative.joined());
    }
}

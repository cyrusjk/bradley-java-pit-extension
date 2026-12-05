package varg;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TallyTest {

    @Test
    void stringsIsThree() {
        assertEquals(3, Tally.strings());
    }

    @Test
    void intsSumToSix() {
        assertEquals(6, Tally.ints());
    }

    @Test
    void explicitIsTwo() {
        assertEquals(2, Tally.explicit());
    }

    @Test
    void noiseIsStable() {
        assertEquals(1, Tally.scalar());
        assertEquals(2, Tally.byReference());
    }
}

package exclusions;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ExclusionsFixtureTest {

    @Test
    void alphaMethodsAreExact() {
        assertEquals(3, Alpha.value());
        assertEquals(4, Alpha.other());
    }

    @Test
    void betaValueIsExact() {
        assertEquals(5, Beta.value());
    }
}

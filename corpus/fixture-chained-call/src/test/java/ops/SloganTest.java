package ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SloganTest {

    @Test
    void buildAppendsTheSuffix() {
        assertEquals("ab", Slogan.build(), "removing the append leaves only the prefix");
    }
}

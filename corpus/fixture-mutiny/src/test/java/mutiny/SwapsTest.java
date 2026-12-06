package mutiny;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Each test asserts the combinator's own tag, so a SWAP_MAP_MUTINY mutant is killed by its rename. */
class SwapsTest {

    @Test
    void multiFlatMapKeepsItsName() {
        assertEquals("flatMap", Swaps.multiFlatMap());
    }

    @Test
    void multiConcatMapKeepsItsName() {
        assertEquals("concatMap", Swaps.multiConcatMap());
    }
}

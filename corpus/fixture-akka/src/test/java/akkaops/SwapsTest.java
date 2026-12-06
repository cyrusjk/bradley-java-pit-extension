package akkaops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Each test asserts the combinator's own tag, so a SWAP_MAP_AKKA mutant is killed by its swap. */
class SwapsTest {

    @Test
    void sourceFlatMapConcatKeepsItsName() {
        assertEquals("flatMapConcat", Swaps.sourceFlatMapConcat());
    }

    @Test
    void sourceFlatMapMergeKeepsItsName() {
        assertEquals("flatMapMerge", Swaps.sourceFlatMapMerge());
    }

    @Test
    void flowFlatMapConcatKeepsItsName() {
        assertEquals("flatMapConcat", Swaps.flowFlatMapConcat());
    }

    @Test
    void flowFlatMapMergeKeepsItsName() {
        assertEquals("flatMapMerge", Swaps.flowFlatMapMerge());
    }
}

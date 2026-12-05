package reactive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Each test asserts the combinator's own tag, so a SWAP_MAP mutant is killed by its rename. */
class SwapsTest {

    @Test
    void fluxConcatMapKeepsItsName() {
        assertEquals("concatMap", Swaps.fluxConcatMap());
    }

    @Test
    void fluxFlatMapKeepsItsName() {
        assertEquals("flatMap", Swaps.fluxFlatMap());
    }

    @Test
    void fluxSwitchMapKeepsItsName() {
        assertEquals("switchMap", Swaps.fluxSwitchMap());
    }

    @Test
    void observableConcatMapKeepsItsName() {
        assertEquals("concatMap", Swaps.observableConcatMap());
    }

    @Test
    void flowableConcatMapKeepsItsName() {
        assertEquals("concatMap", Swaps.flowableConcatMap());
    }
}

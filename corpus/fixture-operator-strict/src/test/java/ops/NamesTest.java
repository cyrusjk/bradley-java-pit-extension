package ops;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class NamesTest {

    private static final List<String> NAMES = List.of("a", "bb", "cccc", "dddddd");

    @Test
    void countsOnlyTheLongNames() {
        assertEquals(2L, Names.countLong(NAMES), "only cccc and dddddd are longer than three letters");
    }

    @Test
    void collectsOnlyTheLongNames() {
        assertEquals(List.of("cccc", "dddddd"), Names.longOnes(NAMES), "the stage selects, it does not copy");
    }
}

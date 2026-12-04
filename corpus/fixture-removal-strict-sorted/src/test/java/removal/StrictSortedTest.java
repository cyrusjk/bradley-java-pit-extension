package removal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class StrictSortedTest {

    @Test
    void sortedDescIsObservable() {
        assertEquals(List.of(3, 3, 3, 2, 1), StrictSorted.sortedDesc(List.of(3, 1, 3, 2, 3)),
                "reverse-order sorts descending");
    }
}

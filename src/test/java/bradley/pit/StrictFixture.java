/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.util.function.Predicate;
import java.util.stream.Stream;

/** Public and in its own file: a mutant is defined in a child class loader. */
public final class StrictFixture {

    private StrictFixture() {
    }

    public static Predicate<String> make() {
        BuildCounter.builds++;
        return value -> true;
    }

    public static long count() {
        return Stream.of("a", "b").filter(make()).count();
    }
}

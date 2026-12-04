/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Records the elements a predicate is asked about.
 *
 * <p>Public and in its own file on purpose: a mutant is defined in a child class loader, so anything
 * it touches lives in a different runtime package and package-private access would fail.
 */
public final class Recorder {

    public static final List<String> SEEN = new ArrayList<>();

    private Recorder() {
    }

    public static void reset() {
        SEEN.clear();
    }

    public static Predicate<String> rejecting(final String unwanted) {
        return value -> {
            SEEN.add(value);
            return !unwanted.equals(value);
        };
    }

    public static Predicate<String> acceptAll() {
        return value -> {
            SEEN.add(value);
            return true;
        };
    }
}

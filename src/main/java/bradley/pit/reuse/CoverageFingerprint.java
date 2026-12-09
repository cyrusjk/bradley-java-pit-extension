/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import java.util.Collection;

/**
 * A class's coverage fingerprint (P6.3): a content-addressed hash over the set of tests that cover
 * the class. A test is represented by its content hash (the P6.2 closure hash of the test class), so
 * a change to a covering test — or a test added or removed — changes the fingerprint, while a rename
 * or reformat (same content) leaves it fixed, and an unrelated test (not covering this class) never
 * enters it. Order- and duplicate-independent.
 */
public final class CoverageFingerprint {

    private CoverageFingerprint() {}

    /** The fingerprint for a class covered by the given test content hashes. */
    @SuppressWarnings("DoNotCallSuggester")
    public static String compute(Collection<String> testClosureHashes) {
        throw new UnsupportedOperationException("P6.3 S1 skeleton — compute() is S5");
    }
}

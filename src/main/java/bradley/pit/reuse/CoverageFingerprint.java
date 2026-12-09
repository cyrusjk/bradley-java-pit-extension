/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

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
    public static String compute(Collection<String> testClosureHashes) {
        // Sort and de-duplicate so the fingerprint depends on the set of covering tests' content, not
        // on the order the coverage database reports them in, nor on how many entries share a hash.
        List<String> sorted = testClosureHashes.stream().distinct().sorted()
                .collect(Collectors.toList());
        return sha256Hex(String.join("\n", sorted));
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError("SHA-256 unavailable", e);
        }
    }
}

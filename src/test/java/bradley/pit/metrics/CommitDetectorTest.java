/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for the P6.6 commit-detector contract, derived from
 * {@code docs/contracts/P6.6.md} and the S1 skeleton's public API only. The {@code @TempDir} is not
 * a git repository, which is exactly the "git unavailable" environment O5 relies on. The test is
 * red with {@link UnsupportedOperationException} until S5 lands.
 */
class CommitDetectorTest {

    @TempDir
    Path tempDir;

    // ---------------------------------------------------------------- O5

    @Test
    void currentReturnsNullWhenDirectoryIsNotARepository() {
        // spec: P6.6#O5 — git unavailable (not a repository) yields null, and the call itself
        // succeeds rather than failing the run.
        assertNull(CommitDetector.current(tempDir),
                "a non-repository directory yields a null commit, not a thrown error");
    }
}

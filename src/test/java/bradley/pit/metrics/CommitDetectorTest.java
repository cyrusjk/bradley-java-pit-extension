/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for the P6.6 commit-detector contract, derived from
 * {@code docs/history/contracts/P6.6.md} and the S1 skeleton's public API only. The {@code @TempDir} is not
 * a git repository, which is exactly the "git unavailable" environment O5 relies on. The test is
 * red with {@link UnsupportedOperationException} until S5 lands.
 */
class CommitDetectorTest {

    @TempDir
    Path tempDir;

    // ---------------------------------------------------------------- O5

    @Test
    void currentReturnsNullWhenDirectoryIsNotARepository() {
        // spec: P6.6#O12 — git unavailable (not a repository) yields null, and the call itself
        // succeeds rather than failing the run.
        assertNull(CommitDetector.current(tempDir),
                "a non-repository directory yields a null commit, not a thrown error");
    }

    @Test
    void currentResolvesHeadFromASubdirectoryOfTheRepository() throws Exception {
        // spec: P6.6#O12 — git resolves the repository from any subdirectory, so anchoring the
        // lookup at the report dir (inside the project) yields the same HEAD as the repo root, never
        // a null just because the anchor is not the project root.
        Path repo = tempDir.resolve("repo");
        Path sub = repo.resolve("build/reports/pitest");
        Files.createDirectories(sub);
        run(repo, "git", "init", "-q");
        run(repo, "git", "-c", "user.email=t@example.com", "-c", "user.name=t",
                "commit", "-q", "--allow-empty", "-m", "init");
        String head = run(repo, "git", "rev-parse", "HEAD").trim();

        assertEquals(head, CommitDetector.current(sub),
                "a subdirectory of the repository resolves to the same HEAD");
    }

    private static String run(Path dir, String... command) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(command)
                .directory(dir.toFile())
                .redirectErrorStream(true)
                .start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = p.waitFor();
        if (code != 0) {
            throw new IOException("command failed (" + code + "): " + String.join(" ", command)
                    + "\n" + out);
        }
        return out;
    }
}

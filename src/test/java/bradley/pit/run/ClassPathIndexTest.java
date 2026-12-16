/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Acceptance tests for the P6.2 classpath index, derived from {@code docs/history/contracts/P6.2.md} and the
 * public API only. Each test names the contract row it encodes — {@code P6.2#O<n>} or
 * {@code P6.2#I<n>} — in its {@code spec:} line.
 */
class ClassPathIndexTest {

    @Test
    void ofPartitionsProjectCodeFromDependencies(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I1 — a code name is project code (byte-resolved for method-granularity walking);
        // a non-code name falls through to the dependency path and is never walked at method granularity.
        writeClass(tempDir, "com.example.Foo", new byte[] {1, 2, 3});
        ClassPathIndex index = ClassPathIndex.of(
                List.of("com.example.Foo"), List.of(tempDir.toString()));

        assertNotNull(index.getProjectClasses().apply("com.example.Foo"));
        assertNull(index.getProjectClasses().apply("com.example.Dep"));
    }

    @Test
    void threeArgOfUsesThePartitionedInputsVerbatim() {
        // spec: P6.2#I8 — the factory defaults to CHA (the sound choice) until config feeds an RtaPolicy in.
        Function<String, byte[]> projectClasses = name -> new byte[] {1};
        Function<String, String> jarHash = name -> "deadbeef";
        Set<String> names = Set.of("com.example.Foo");

        ClassPathIndex index = ClassPathIndex.of(projectClasses, jarHash, names);

        assertSame(projectClasses, index.getProjectClasses());
        assertSame(jarHash, index.getJarHash());
        assertEquals(names, index.getProjectClassNames());
        assertNotNull(index.getRtaPolicy());
        assertFalse(index.getRtaPolicy().isRtaSafe("com.example.Foo"));
    }

    @Test
    void projectClassNamesIsUnmodifiable() {
        // spec: P6.2#I1 — the project set is a fixed boundary; callers must not mutate it into an
        // inconsistent walk.
        ClassPathIndex index = ClassPathIndex.of(name -> null, name -> null, Set.of("com.example.Foo"));

        assertThrows(UnsupportedOperationException.class,
                () -> index.getProjectClassNames().add("com.example.Bar"));
    }

    @Test
    void directoryClassNamesWalksEveryProjectClass(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I1 — soundness: every directory class is walked, so no project class is silently skipped.
        writeClass(tempDir, "com.example.Foo", new byte[] {1});
        writeClass(tempDir, "com.example.Bar", new byte[] {2});
        writeClass(tempDir, "com.example.sub.Baz", new byte[] {3});
        Files.write(tempDir.resolve("notes.txt"), new byte[] {4});

        List<String> names = ClassPathIndex.directoryClassNames(List.of(tempDir.toString()));

        assertTrue(names.contains("com.example.Foo"));
        assertTrue(names.contains("com.example.Bar"));
        assertTrue(names.contains("com.example.sub.Baz"));
        assertFalse(names.contains("notes"));
        assertEquals(3, names.size());
    }

    @Test
    void directoryClassNamesSkipsNonDirectoryElements(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I1 — a jar is a dependency leaf, not walked; only directories contribute class names.
        Path jar = tempDir.resolve("lib.jar");
        writeJar(jar, "com/example/Foo.class", new byte[] {1});

        List<String> names = ClassPathIndex.directoryClassNames(List.of(jar.toString()));

        assertTrue(names.isEmpty());
    }

    @Test
    void jarHashUsesContentNotIdentity(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I3 — the jar contributes the hash of its bytes, so a content change under the same
        // name changes the hash.
        Path jar = tempDir.resolve("lib.jar");
        writeJar(jar, "com/example/Foo.class", new byte[] {1, 2, 3});
        String before = ClassPathIndex.of(List.of(), List.of(jar.toString()))
                .getJarHash().apply("com.example.Foo");
        writeJar(jar, "com/example/Foo.class", new byte[] {4, 5, 6});
        String after = ClassPathIndex.of(List.of(), List.of(jar.toString()))
                .getJarHash().apply("com.example.Foo");

        assertNotEquals(before, after);
    }

    @Test
    void sha256MatchesTheKnownDigest(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I3 — the hash is the SHA-256 of the container's bytes, verified against a known digest.
        writeClass(tempDir, "com.example.Foo", new byte[0]);
        String hash = ClassPathIndex.of(List.of(), List.of(tempDir.toString()))
                .getJarHash().apply("com.example.Foo");

        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hash);
    }

    @Test
    void jarHashFallsThroughAJarWithoutTheEntryToTheDir(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#O3 — a class absent from a jar but present as a directory class resolves through the
        // directory's class-file hash, not the jar's.
        Path jar = tempDir.resolve("lib.jar");
        writeJar(jar, "com/example/Other.class", new byte[] {1, 2, 3});
        writeClass(tempDir, "com.example.Foo", new byte[0]);

        String hash = ClassPathIndex.of(List.of(), List.of(jar.toString(), tempDir.toString()))
                .getJarHash().apply("com.example.Foo");

        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hash);
    }

    @Test
    void jarHashTreatsZipLikeAJar(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I3 — a dependency container is hashed by content regardless of .jar vs .zip suffix.
        Path zip = tempDir.resolve("lib.zip");
        writeJar(zip, "com/example/Foo.class", new byte[] {1});
        String hash = ClassPathIndex.of(List.of(), List.of(zip.toString()))
                .getJarHash().apply("com.example.Foo");

        assertNotNull(hash);
    }

    @Test
    void jarHashIsDeterministicAcrossIndexes(@TempDir Path tempDir) throws Exception {
        // spec: P6.2#I6 — two runs over identical inputs produce identical keys; the closure is
        // order-independent and free of per-instance state.
        writeClass(tempDir, "com.example.Foo", new byte[] {7});
        String first = ClassPathIndex.of(List.of(), List.of(tempDir.toString()))
                .getJarHash().apply("com.example.Foo");
        String second = ClassPathIndex.of(List.of(), List.of(tempDir.toString()))
                .getJarHash().apply("com.example.Foo");

        assertEquals(first, second);
    }

    @Test
    void jarHashYieldsNullForAnUnresolvedClass(@TempDir Path tempDir) {
        // spec: P6.2#I7 — a class that resolves nowhere (a JDK name such as java.lang.String) contributes
        // nothing and is never an error.
        ClassPathIndex index = ClassPathIndex.of(List.of(), List.of(tempDir.toString()));

        assertNull(index.getJarHash().apply("java.lang.String"));
    }

    private static void writeClass(Path dir, String className, byte[] bytes) throws Exception {
        Path file = dir.resolve(className.replace('.', '/') + ".class");
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }

    private static void writeJar(Path jar, String entryName, byte[] bytes) throws Exception {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new ZipEntry(entryName));
            out.write(bytes);
            out.closeEntry();
        }
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P5.4 jar-backed class-byte source, derived from
 * {@code docs/history/contracts/P5.4.md}. Mirrors {@link ClassByteSourceTest} but resolves bytes from a jar
 * on the classpath rather than a directory. Each test names the contract row it encodes —
 * {@code P5.4#O<n>} — in its {@code spec:} line.
 */
class JarClassByteSourceTest {

    @Test
    void applyReadsTheClassBytesForTheDottedName(@TempDir Path tempDir) throws Exception {
        // spec: P5.4#O1 — a dotted name whose .class exists inside the jar resolves to the slashed
        // entry and returns exactly those bytes.
        byte[] bytes = classBytes("com.example.Foo");
        Path jar = writeJar(tempDir, "com.example.Foo", bytes);

        byte[] read = new JarClassByteSource(jar).apply("com.example.Foo");

        assertArrayEquals(bytes, read, "the dotted name must resolve to the slashed entry");
    }

    @Test
    void missingClassFailsLoudlyNamingTheClass(@TempDir Path tempDir) throws Exception {
        // spec: P5.4#O2 — a class name with no .class entry in the jar fails loudly naming the
        // class, never silently yields null.
        Path jar = writeJar(tempDir, "com.example.Foo", classBytes("com.example.Foo"));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> new JarClassByteSource(jar).apply("com.example.Missing"));

        assertTrue(e.getMessage().contains("com.example.Missing"),
                "the failure must name the class whose bytes are absent");
    }

    @Test
    void unreadableJarFailsLoudly(@TempDir Path tempDir) {
        // spec: P5.4#O2 — an unreadable source fails loudly naming the location searched (the jar
        // path), the jar-level analogue of a missing class.
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> new JarClassByteSource(tempDir.resolve("nope.jar")));

        assertTrue(e.getMessage().contains("nope.jar"),
                "the failure must name the jar that could not be read");
    }

    private static byte[] classBytes(String className) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static Path writeJar(Path dir, String className, byte[] bytes) throws Exception {
        Path jar = dir.resolve("test.jar");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar))) {
            out.putNextEntry(new ZipEntry(className.replace('.', '/') + ".class"));
            out.write(bytes);
            out.closeEntry();
        }
        return jar;
    }
}

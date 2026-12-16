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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Opcodes;

/**
 * Blind acceptance tests for the P5.4 class-byte source, derived from
 * {@code docs/history/contracts/P5.4.md} and the S1 skeleton's public API only. {@link ClassByteSource#apply}
 * throws, so every test is red until S5 lands it. Each test names the contract row it encodes —
 * {@code P5.4#O<n>} — in its {@code spec:} line.
 */
class ClassByteSourceTest {

    @Test
    void applyReadsTheClassBytesForTheDottedName(@TempDir Path tempDir) throws Exception {
        // spec: P5.4#O1 — a dotted name whose .class exists resolves to the slashed path and returns
        // exactly the file's bytes, never the dotted-name path.
        byte[] bytes = classBytes("com.example.Foo");
        writeClass(tempDir, "com.example.Foo", bytes);

        byte[] read = new ClassByteSource(tempDir).apply("com.example.Foo");

        assertArrayEquals(bytes, read, "the dotted name must resolve to the slashed path");
    }

    @Test
    void missingClassFailsLoudlyNamingTheClass(@TempDir Path tempDir) {
        // spec: P5.4#O2 — a class name with no .class under the dir fails loudly naming the class,
        // never silently yields null.
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> new ClassByteSource(tempDir).apply("com.example.Missing"));

        assertTrue(e.getMessage().contains("com.example.Missing"),
                "the failure must name the class whose bytes are absent");
    }

    private static byte[] classBytes(String className) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, className.replace('.', '/'), null,
                "java/lang/Object", null);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void writeClass(Path dir, String className, byte[] bytes) throws Exception {
        Path file = dir.resolve(className.replace('.', '/') + ".class");
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
    }
}

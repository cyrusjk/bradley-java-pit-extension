/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads a compiled class's bytes from a jar on the classpath, keyed by dotted class name. Pairs
 * with {@link ClassByteSource} (directories) so the collector can resolve bytes for code under test
 * whether it ships as classes on disk or inside a jar.
 */
public final class JarClassByteSource implements Function<String, byte[]> {

    private final ZipFile jar;

    public JarClassByteSource(Path jar) {
        try {
            this.jar = new ZipFile(jar.toFile());
        } catch (IOException e) {
            throw new IllegalArgumentException("not a readable jar: " + jar, e);
        }
    }

    @Override
    public byte[] apply(String className) {
        ZipEntry entry = jar.getEntry(className.replace('.', '/') + ".class");
        if (entry == null) {
            throw new IllegalArgumentException("no class " + className + " in " + jar.getName());
        }
        try (InputStream in = jar.getInputStream(entry)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "no class bytes for " + className + " (in " + jar.getName() + ")", e);
        }
    }
}

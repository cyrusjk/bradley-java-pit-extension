/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;

/**
 * Reads a compiled class's bytes from a classes directory, keyed by dotted class name.
 */
public final class ClassByteSource implements Function<String, byte[]> {

    private final Path classesDir;

    public ClassByteSource(Path classesDir) {
        this.classesDir = classesDir;
    }

    @Override
    public byte[] apply(String className) {
        Path file = classesDir.resolve(className.replace('.', '/') + ".class");
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new IllegalArgumentException(
                    "no class bytes for " + className + " (looked in " + classesDir + ")", e);
        }
    }
}

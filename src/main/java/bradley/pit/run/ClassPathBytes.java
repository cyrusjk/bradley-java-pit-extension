/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Builds the classpath-wide class-byte lookup. Shared by the collector and the reuse engine so both
 * key a mutant identically — a differing byte source would split one mutant across two keys and
 * break the one-store invariant.
 */
public final class ClassPathBytes {

    private ClassPathBytes() {}

    /** Searches the classpath's directories and jars for a class's bytes, by java name. */
    @SuppressWarnings("PMD.EmptyCatchBlock") // a class absent from one entry falls through to the next
    public static Function<String, byte[]> fromClasspath(Collection<String> classpath) {
        List<Function<String, byte[]>> sources = new ArrayList<>();
        for (String element : classpath) {
            Path path = Path.of(element);
            if (Files.isDirectory(path)) {
                sources.add(new ClassByteSource(path));
            } else if (Files.isRegularFile(path) && (element.endsWith(".jar") || element.endsWith(".zip"))) {
                sources.add(new JarClassByteSource(path));
            }
        }
        return new Function<String, byte[]>() {
            private final Map<String, Optional<byte[]>> cache = new ConcurrentHashMap<>();

            @Override
            public byte[] apply(String className) {
                return cache.computeIfAbsent(className, name -> {
                    for (Function<String, byte[]> source : sources) {
                        try {
                            return Optional.of(source.apply(name));
                        } catch (IllegalArgumentException missing) {
                            // not under this entry; try the next classpath element
                        }
                    }
                    return Optional.empty();
                }).orElse(null);
            }
        };
    }
}

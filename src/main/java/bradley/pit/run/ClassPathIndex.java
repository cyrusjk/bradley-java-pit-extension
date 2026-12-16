/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.pit.bytecode.RtaPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.zip.ZipFile;

/**
 * The three inputs {@link bradley.pit.bytecode.ClosureHash} needs, built once from the classpath:
 * which classes are project code (walked at method granularity), which jars contain the rest (hashed
 * as leaves), and the full set of project class names (so CHA can enumerate a receiver's subtypes).
 *
 * <p>Project classes are the code under mutation (PIT's target classes); every other class is a
 * dependency and contributes its container's content hash — a jar contributes the hash of its bytes,
 * a directory the hash of the individual class file. The RTA policy defaults to CHA-everywhere until
 * the config plumbing (P6.2 #3) feeds it in.
 */
public final class ClassPathIndex {

    private static final String CLASS_SUFFIX = ".class";

    private final Function<String, byte[]> projectClasses;
    private final Function<String, String> jarHash;
    private final Set<String> projectClassNames;
    private final RtaPolicy rtaPolicy;

    private ClassPathIndex(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            Set<String> projectClassNames,
            RtaPolicy rtaPolicy) {
        this.projectClasses = projectClasses;
        this.jarHash = jarHash;
        this.projectClassNames = projectClassNames;
        this.rtaPolicy = rtaPolicy;
    }

    /** Builds the index from the code under mutation (dotted class names) and the full classpath. */
    public static ClassPathIndex of(Collection<String> codeClassNames, Collection<String> classPathElements) {
        Set<String> code = Set.copyOf(codeClassNames);
        Function<String, byte[]> allBytes = ClassPathBytes.fromClasspath(classPathElements);
        Function<String, byte[]> projectClasses = name -> code.contains(name) ? allBytes.apply(name) : null;
        return new ClassPathIndex(projectClasses, jarHash(classPathElements), code, RtaPolicy.cha());
    }

    /** Builds the index from already-partitioned inputs (used by tests and future config plumbing). */
    public static ClassPathIndex of(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            Set<String> projectClassNames) {
        return new ClassPathIndex(projectClasses, jarHash, projectClassNames, RtaPolicy.cha());
    }

    public Function<String, byte[]> getProjectClasses() {
        return projectClasses;
    }

    public Function<String, String> getJarHash() {
        return jarHash;
    }

    public Set<String> getProjectClassNames() {
        return Collections.unmodifiableSet(projectClassNames);
    }

    public RtaPolicy getRtaPolicy() {
        return rtaPolicy;
    }

    /**
     * The dotted names of every {@code .class} under the classpath's directory elements. This is the
     * "project" set for the test-facing closure (P6.3): every directory class — test, fixture and
     * main alike — is walked at method granularity, and only jar classes are hashed as leaves.
     */
    public static List<String> directoryClassNames(Collection<String> classPathElements) {
        List<String> names = new ArrayList<>();
        for (String element : classPathElements) {
            Path dir = Path.of(element);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (var files = Files.walk(dir)) {
                files.filter(p -> p.toString().endsWith(CLASS_SUFFIX))
                        .forEach(p -> names.add(dir.relativize(p).toString()
                                .substring(0, dir.relativize(p).toString().length() - CLASS_SUFFIX.length())
                                .replace('/', '.')));
            } catch (IOException ignored) {
                // an unreadable directory contributes nothing
            }
        }
        return names;
    }

    /** A lazily-populated map from a non-project class name to its container's content hash. */
    private static Function<String, String> jarHash(Collection<String> classPathElements) {
        List<Path> jars = new ArrayList<>();
        List<Path> dirs = new ArrayList<>();
        for (String element : classPathElements) {
            Path path = Path.of(element);
            if (Files.isDirectory(path)) {
                dirs.add(path);
            } else if (element.endsWith(".jar") || element.endsWith(".zip")) {
                jars.add(path);
            }
        }
        Map<String, String> cache = new HashMap<>();
        Map<Path, String> jarDigests = new HashMap<>();
        return className -> {
            if (cache.containsKey(className)) {
                return cache.get(className);
            }
            String hash = null;
            for (Path jar : jars) {
                if (jarContains(jar, className)) {
                    hash = jarDigests.computeIfAbsent(jar, ClassPathIndex::sha256);
                    break;
                }
            }
            if (null == hash) {
                for (Path dir : dirs) {
                    Path file = dir.resolve(className.replace('.', '/') + CLASS_SUFFIX);
                    if (Files.isRegularFile(file)) {
                        hash = sha256(file);
                        break;
                    }
                }
            }
            cache.put(className, hash);
            return hash;
        };
    }

    private static boolean jarContains(Path jar, String className) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return zip.getEntry(className.replace('.', '/') + CLASS_SUFFIX) != null;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static String sha256(Path file) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalArgumentException("cannot hash " + file, e);
        }
    }
}

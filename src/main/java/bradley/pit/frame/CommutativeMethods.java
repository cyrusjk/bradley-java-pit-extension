/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Which callees {@link SwapParamsBase} must not swap because the call is commutative: exchanging
 * the last two arguments yields an equivalent mutant that no input can kill.
 *
 * <p>The well-known JDK methods are built in. A user adds their own by shipping a
 * {@code META-INF/bradley/commutative.txt} resource on the classpath — one entry per line, the
 * JVM internal owner name (slashes) followed by {@code .}, the method name, a space, and the JVM
 * method descriptor, so overloads are distinguished ({@code Math.max(II)I} is skipped but a
 * hypothetical non-commutative overload of the same name is not). {@code #} comments and blank
 * lines are ignored. Every copy of the resource on the classpath is merged, so the user's list
 * extends rather than replaces the built-in set.
 *
 * <p>The list is read once per JVM and is deterministic, which matters: PIT forks a minion process
 * per mutant, and the mutator must decide identically in the analysing and the test-running process.
 * A classpath resource is the one mechanism that reaches both.
 */
public final class CommutativeMethods {

    private static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    private static final Set<String> BUILT_IN = Set.of(
            "java/lang/Math.max(II)I",
            "java/lang/Math.max(JJ)J",
            "java/lang/Math.max(FF)F",
            "java/lang/Math.max(DD)D",
            "java/lang/Math.min(II)I",
            "java/lang/Math.min(JJ)J",
            "java/lang/Math.min(FF)F",
            "java/lang/Math.min(DD)D",
            "java/util/Objects.equals(Ljava/lang/Object;Ljava/lang/Object;)Z");

    private static final Set<String> USER_DEFINED = load("META-INF/bradley/commutative.txt");

    private CommutativeMethods() {
    }

    public static boolean isCommutative(final String owner, final String name, final String desc) {
        final String key = owner + "." + name + desc;
        return BUILT_IN.contains(key) || USER_DEFINED.contains(key);
    }

    @SuppressWarnings("PMD.UseProperClassLoader") // the resource ships on the plugin's own classpath
    private static Set<String> load(final String resource) {
        final Set<String> entries = new HashSet<>();
        final ClassLoader loader = CommutativeMethods.class.getClassLoader();
        final Enumeration<URL> urls;
        try {
            urls = loader.getResources(resource);
        } catch (final IOException e) {
            LOG.warning("bradley.pit: cannot enumerate " + resource + " — " + e.getMessage());
            return entries;
        }
        while (urls.hasMoreElements()) {
            read(urls.nextElement(), entries);
        }
        return entries;
    }

    private static void read(final URL url, final Set<String> entries) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(url.openStream(), StandardCharsets.UTF_8))) {
            while (true) {
                final String line = reader.readLine();
                if (line == null) {
                    break;
                }
                final String entry = line.trim();
                if (entry.isEmpty() || entry.startsWith("#")) {
                    continue;
                }
                final int space = entry.indexOf(' ');
                if (space < 0) {
                    LOG.warning(
                            "bradley.pit: commutative entry without a descriptor, skipping: "
                                    + entry);
                    continue;
                }
                entries.add(entry.substring(0, space).trim() + entry.substring(space).trim());
            }
        } catch (final IOException e) {
            LOG.warning("bradley.pit: cannot read " + url + " — " + e.getMessage());
        }
    }
}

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
 * JVM internal owner name (slashes) followed by {@code .} and the method name; {@code #} comments
 * and blank lines are ignored. Every copy of the resource on the classpath is merged, so the user's
 * list extends rather than replaces the built-in set.
 *
 * <p>The list is read once per JVM and is deterministic, which matters: PIT forks a minion process
 * per mutant, and the mutator must decide identically in the analysing and the test-running process.
 * A classpath resource is the one mechanism that reaches both.
 */
public final class CommutativeMethods {

    private static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    private static final Set<String> BUILT_IN = Set.of(
            "java/lang/Math.max",
            "java/lang/Math.min",
            "java/util/Objects.equals");

    private static final Set<String> USER_DEFINED = load("META-INF/bradley/commutative.txt");

    private CommutativeMethods() {
    }

    public static boolean isCommutative(final String owner, final String name) {
        final String key = owner + "." + name;
        return BUILT_IN.contains(key) || USER_DEFINED.contains(key);
    }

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
            for (String line; (line = reader.readLine()) != null; ) {
                final String entry = line.trim();
                if (entry.isEmpty() || entry.startsWith("#")) {
                    continue;
                }
                entries.add(entry);
            }
        } catch (final IOException e) {
            LOG.warning("bradley.pit: cannot read " + url + " — " + e.getMessage());
        }
    }
}

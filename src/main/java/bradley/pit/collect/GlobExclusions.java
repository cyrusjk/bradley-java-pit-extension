/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.collect;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.PatternSyntaxException;
import org.jspecify.annotations.Nullable;
import org.pitest.util.Glob;

/**
 * The glob-exclusion surface (contract P3.5): the configured patterns, compiled to PIT's own
 * {@link Glob} — the vocabulary of PIT's class globs, not a second dialect — in configured order.
 * A mutant is excluded when any pattern matches its dotted class name or its class-qualified
 * method address {@code ClassName#methodName} ({@code #} is literal in the dialect). The recorded
 * reason is the first pattern in configured order that matches, so overlapping patterns are
 * deterministic: one exclusion, one reason.
 *
 * <p>A blank pattern or one that does not compile fails loudly, naming the pattern and its
 * position — a silent no-op pattern is the failure this surface exists to end.
 */
public final class GlobExclusions {

    private final List<String> patterns;
    private final List<Glob> compiled;

    private GlobExclusions(List<String> patterns, List<Glob> compiled) {
        this.patterns = patterns;
        this.compiled = compiled;
    }

    /** The empty set — no exclusion configured. */
    public static GlobExclusions none() {
        return new GlobExclusions(List.of(), List.of());
    }

    /**
     * Compiles every pattern in configured order. A blank pattern or one the dialect cannot
     * compile fails with an {@link IllegalArgumentException} naming the pattern and its 1-based
     * position.
     */
    public static GlobExclusions of(List<String> patterns) {
        Objects.requireNonNull(patterns, "patterns");
        List<Glob> compiled = new ArrayList<>(patterns.size());
        for (int i = 0; i < patterns.size(); i++) {
            String pattern = patterns.get(i);
            if (null == pattern || pattern.trim().isEmpty()) {
                throw new IllegalArgumentException(
                        "blank exclusion glob at position " + (i + 1) + " of " + patterns.size());
            }
            compiled.add(compile(pattern, i + 1));
        }
        return new GlobExclusions(List.copyOf(patterns), List.copyOf(compiled));
    }

    private static Glob compile(String pattern, int position) {
        try {
            return new Glob(pattern);
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException(
                    "unusable exclusion glob at position " + position + ": '" + pattern + "'", e);
        }
    }

    /** The configured patterns, in configured order, immutable. */
    public List<String> patterns() {
        return List.copyOf(patterns);
    }

    public boolean isEmpty() {
        return patterns.isEmpty();
    }

    /**
     * The first pattern in configured order that matches the mutant's targets — its dotted class
     * name, or its class-qualified method address — or {@code null} when none matches. Within one
     * pattern the class name is checked first; the returned value is the reason.
     */
    public @Nullable String match(String className, String methodName) {
        String address = className + "#" + methodName;
        for (int i = 0; i < compiled.size(); i++) {
            Glob glob = compiled.get(i);
            if (glob.matches(className) || glob.matches(address)) {
                return patterns.get(i);
            }
        }
        return null;
    }
}

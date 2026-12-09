/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import java.util.List;

/**
 * How virtual dispatch is resolved in the closure hash (P6.2): whether a virtual call on a declared
 * type folds in every subtype (Class Hierarchy Analysis, the sound default) or only the subtypes that
 * are actually {@code new}-ed in walked code (Rapid Type Analysis, a precision optimisation).
 *
 * <p>CHA is always what runs unless a type is declared RTA-safe. RTA is sound only when the type's
 * concrete receivers are known to be {@code new}-ed in code the walk can see — i.e. the program is
 * <em>closed-world</em> with respect to that type (no dependency injection, reflection, or
 * serialisation instantiating it). Asserting closed-world wrongly silently misses an impl change, so
 * RTA is opt-in, never the default.
 *
 * <p>A type is RTA-safe when {@link #closedWorld} is set, or when its dotted name matches one of
 * {@link #safeTypes}. Matching is a glob over dotted class names, following PIT's
 * {@code targetClasses}/{@code excludedClasses} convention: {@code *} matches any characters
 * (including {@code .}), {@code ?} matches one character, and a pattern with no wildcard is an exact
 * class name. Examples: {@code com.foo.api.*} (every class under that package),
 * {@code com.foo.api.*Service} (every class ending in {@code Service}).
 */
public final class RtaPolicy {

    private final boolean closedWorld;
    private final List<String> safeTypes;

    private RtaPolicy(boolean closedWorld, List<String> safeTypes) {
        this.closedWorld = closedWorld;
        this.safeTypes = safeTypes;
    }

    /** CHA everywhere — the sound default. */
    public static RtaPolicy cha() {
        return new RtaPolicy(false, List.of());
    }

    /** RTA for every virtual call — the code base is asserted closed-world (no DI/reflection). */
    public static RtaPolicy closedWorld() {
        return new RtaPolicy(true, List.of());
    }

    /** RTA for virtual calls whose declared type matches a glob; CHA everywhere else. */
    public static RtaPolicy of(List<String> safeTypes) {
        return new RtaPolicy(false, List.copyOf(safeTypes));
    }

    /** Whether RTA is sound for a virtual call whose declared type is {@code dottedType}. */
    public boolean isRtaSafe(String dottedType) {
        if (closedWorld) {
            return true;
        }
        for (String pattern : safeTypes) {
            if (globMatches(pattern, dottedType)) {
                return true;
            }
        }
        return false;
    }

    /** Glob-to-regex over a dotted class name: {@code *} to {@code .*}, {@code ?} to {@code .}. */
    private static boolean globMatches(String pattern, String dottedName) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            switch (c) {
                case '*':
                    regex.append(".*");
                    break;
                case '?':
                    regex.append('.');
                    break;
                default:
                    if (".$+{}[]()|^\\".indexOf(c) >= 0) {
                        regex.append('\\');
                    }
                    regex.append(c);
            }
        }
        return dottedName.matches(regex.toString());
    }
}

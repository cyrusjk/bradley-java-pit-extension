/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.Map;

/**
 * The raw member values of one annotation occurrence: parameter name to value ({@code String} for a
 * scalar or enum member, {@code String[]} for an array member). The scanner collects members
 * generically; an {@link AnnotationReader} gives them their annotation-specific types and meaning.
 * Presence is meaningful: {@link #has} distinguishes an omitted member (the annotation's default)
 * from an explicitly empty array.
 */
public final class RawAnnotation {

    private final Map<String, Object> members;

    RawAnnotation(Map<String, Object> members) {
        this.members = members;
    }

    /**
     * Whether the member was written at all (an omitted member never fires ASM's visit).
     *
     * @param name the member name
     * @return whether the member was present
     */
    public boolean has(String name) {
        return members.containsKey(name);
    }

    /**
     * A scalar or enum member's value (an enum as its constant name), or {@code null} when absent.
     *
     * @param name the member name
     * @return the string value, or {@code null}
     */
    public String string(String name) {
        return (String) members.get(name);
    }

    /**
     * An array member's values, or {@code null} when the member was omitted (present-empty is an
     * empty array).
     *
     * @param name the member name
     * @return the array values, or {@code null}
     */
    public String[] strings(String name) {
        return (String[]) members.get(name);
    }
}

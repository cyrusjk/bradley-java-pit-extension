/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.api;

import java.util.Objects;

/**
 * Where a mutation applies: the address reports, baselines and suppressions agree on.
 *
 * <p>{@code sourceLine} is {@code 0} when the instruction has no line of its own — a synthetic
 * anchor (an annotation) or an instruction relocated from another method (an inlined body).
 * Callers must treat {@code 0} as "address the enclosing element, not a line".
 */
public final class Site {

    private final String owner;
    private final String method;
    private final String descriptor;
    private final int instructionIndex;
    private final int sourceLine;

    public Site(final String owner, final String method, final String descriptor,
                final int instructionIndex, final int sourceLine) {
        this.owner = requireText(owner, "owner");
        this.method = requireText(method, "method");
        this.descriptor = requireText(descriptor, "descriptor");
        if (instructionIndex < 0) {
            throw new IllegalArgumentException("instructionIndex < 0: " + instructionIndex);
        }
        if (sourceLine < 0) {
            throw new IllegalArgumentException("sourceLine < 0: " + sourceLine);
        }
        this.instructionIndex = instructionIndex;
        this.sourceLine = sourceLine;
    }

    private static String requireText(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isEmpty()) {
            throw new IllegalArgumentException(name + " is empty");
        }
        return value;
    }

    public String owner() {
        return owner;
    }

    public String method() {
        return method;
    }

    public String descriptor() {
        return descriptor;
    }

    public int instructionIndex() {
        return instructionIndex;
    }

    public int sourceLine() {
        return sourceLine;
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Site)) {
            return false;
        }
        final Site that = (Site) other;
        return instructionIndex == that.instructionIndex
                && sourceLine == that.sourceLine
                && owner.equals(that.owner)
                && method.equals(that.method)
                && descriptor.equals(that.descriptor);
    }

    @Override
    public int hashCode() {
        return Objects.hash(owner, method, descriptor, instructionIndex, sourceLine);
    }

    @Override
    public String toString() {
        return owner + "#" + method + descriptor + "@insn" + instructionIndex
                + (sourceLine == 0 ? "" : ":L" + sourceLine);
    }
}

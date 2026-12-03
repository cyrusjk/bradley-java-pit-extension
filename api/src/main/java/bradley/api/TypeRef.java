/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.api;

import java.util.Objects;

/**
 * A JVM type as it appears on the operand stack, parsed once from its descriptor.
 *
 * <p>Erasure is all that is available here: the constant pool stores descriptors, not generic
 * signatures. Operators that need {@code List<A>} versus {@code List<B>} must obtain the signature
 * from the adapter, not from this type.
 */
public final class TypeRef {

    /** The four kinds a descriptor can denote. Only {@link #VOID} is not a stack value. */
    public enum Kind {
        PRIMITIVE, REFERENCE, ARRAY, VOID
    }

    private final Kind kind;
    private final String descriptor;
    private final String internalName;
    private final TypeRef element;

    private TypeRef(final Kind kind, final String descriptor, final String internalName,
                    final TypeRef element) {
        this.kind = kind;
        this.descriptor = descriptor;
        this.internalName = internalName;
        this.element = element;
    }

    public static TypeRef ofDescriptor(final String descriptor) {
        Objects.requireNonNull(descriptor, "descriptor");
        final int[] pos = {0};
        final TypeRef parsed = parse(descriptor, pos);
        if (pos[0] != descriptor.length()) {
            throw new IllegalArgumentException("trailing characters in descriptor: " + descriptor);
        }
        return parsed;
    }

    private static TypeRef parse(final String d, final int[] pos) {
        if (pos[0] >= d.length()) {
            throw new IllegalArgumentException("empty or truncated descriptor: " + d);
        }
        final char c = d.charAt(pos[0]);
        switch (c) {
            case 'V':
                pos[0]++;
                return new TypeRef(Kind.VOID, "V", null, null);
            case 'B':
            case 'C':
            case 'D':
            case 'F':
            case 'I':
            case 'J':
            case 'S':
            case 'Z':
                pos[0]++;
                return new TypeRef(Kind.PRIMITIVE, String.valueOf(c), null, null);
            case 'L': {
                final int start = pos[0];
                final int end = d.indexOf(';', start);
                if (end < 0) {
                    throw new IllegalArgumentException("unterminated reference type: " + d);
                }
                final String name = d.substring(start + 1, end);
                if (name.isEmpty()) {
                    throw new IllegalArgumentException("empty class name: " + d);
                }
                pos[0] = end + 1;
                return new TypeRef(Kind.REFERENCE, d.substring(start, pos[0]), name, null);
            }
            case '[': {
                pos[0]++;
                final TypeRef element = parse(d, pos);
                if (element.kind == Kind.VOID) {
                    throw new IllegalArgumentException("array of void: " + d);
                }
                return new TypeRef(Kind.ARRAY, d.substring(0, pos[0]), null, element);
            }
            default:
                throw new IllegalArgumentException("not a type descriptor: " + d);
        }
    }

    public Kind kind() {
        return kind;
    }

    /** The descriptor this type was parsed from. */
    public String descriptor() {
        return descriptor;
    }

    /** The erased internal name ({@code java/lang/String}) for a reference type; null otherwise. */
    public String internalName() {
        return internalName;
    }

    /** The element type of an array; throws for anything that is not an array. */
    public TypeRef elementType() {
        if (kind != Kind.ARRAY) {
            throw new IllegalStateException("not an array: " + descriptor);
        }
        return element;
    }

    /** False only for {@code void}, which occupies no stack slot. */
    public boolean isStackValue() {
        return kind != Kind.VOID;
    }

    public boolean isReference() {
        return kind == Kind.REFERENCE || kind == Kind.ARRAY;
    }

    @Override
    public boolean equals(final Object other) {
        return this == other
                || (other instanceof TypeRef && descriptor.equals(((TypeRef) other).descriptor));
    }

    @Override
    public int hashCode() {
        return descriptor.hashCode();
    }

    @Override
    public String toString() {
        return descriptor;
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TypeRefTest {

    // oracle: JVMS §4.3.2 — field descriptors; the constant pool spells types this way, so the
    // frame model must read them correctly or every operator reasons about the wrong stack.
    @Test
    void parsesPrimitivesAndReferencesAndArrays() {
        final TypeRef intRef = TypeRef.ofDescriptor("I");
        assertEquals(TypeRef.Kind.PRIMITIVE, intRef.kind());
        assertEquals("I", intRef.descriptor());

        final TypeRef stringRef = TypeRef.ofDescriptor("Ljava/lang/String;");
        assertEquals(TypeRef.Kind.REFERENCE, stringRef.kind());
        assertEquals("java/lang/String", stringRef.internalName());

        final TypeRef intArray = TypeRef.ofDescriptor("[I");
        assertEquals(TypeRef.Kind.ARRAY, intArray.kind());
        assertEquals(TypeRef.ofDescriptor("I"), intArray.elementType());

        final TypeRef objectArray = TypeRef.ofDescriptor("[[Ljava/util/List;");
        assertEquals(TypeRef.Kind.ARRAY, objectArray.kind());
        assertEquals("java/util/List", objectArray.elementType().elementType().internalName());
    }

    // oracle: JVMS §4.3.2 — an object type always ends with ';' and a descriptor is fully
    // consumed; a truncated one must be rejected rather than silently mis-parsed.
    @Test
    void rejectsMalformedDescriptors() {
        assertThrows(IllegalArgumentException.class, () -> TypeRef.ofDescriptor(""));
        assertThrows(IllegalArgumentException.class, () -> TypeRef.ofDescriptor("Ljava/lang/String"));
        assertThrows(IllegalArgumentException.class, () -> TypeRef.ofDescriptor("L;"));
        assertThrows(IllegalArgumentException.class, () -> TypeRef.ofDescriptor("Q"));
        assertThrows(IllegalArgumentException.class, () -> TypeRef.ofDescriptor("II"));
    }

    // oracle: JVMS §4.3.2 — void is a return type only, never a stack value; treating it as one
    // would let an operator "pop" a value that does not exist.
    @Test
    void voidIsNotAStackValue() {
        final TypeRef voidRef = TypeRef.ofDescriptor("V");
        assertEquals(TypeRef.Kind.VOID, voidRef.kind());
        assertFalse(voidRef.isStackValue());
        assertTrue(TypeRef.ofDescriptor("I").isStackValue());
    }
}

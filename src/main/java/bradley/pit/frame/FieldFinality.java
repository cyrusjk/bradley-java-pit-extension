/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.FieldVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Answers "is this field {@code final}?" by reading the owner class's field flags from its bytes,
 * exactly as PIT reads them (the context classloader serves the subject classpath during mutation).
 */
final class FieldFinality {

    private static final Map<String, Map<String, Boolean>> CACHE = new ConcurrentHashMap<>();

    private FieldFinality() {}

    static boolean isFinal(String owner, String fieldName) {
        Map<String, Boolean> fields = CACHE.computeIfAbsent(owner, FieldFinality::load);
        return fields.getOrDefault(fieldName, false);
    }

    @SuppressWarnings("PMD.EmptyCatchBlock") // unreadable bytecode means non-final, not an error
    private static Map<String, Boolean> load(String owner) {
        Map<String, Boolean> fields = new HashMap<>();
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try (InputStream in = loader.getResourceAsStream(owner + ".class")) {
            if (in == null) {
                return fields; // owner not resolvable (foreign/lazy class) — assume non-final
            }
            ClassReader reader = new ClassReader(in);
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                @SuppressWarnings("NullAway") // returning null is how ASM skips a field's contents
                public FieldVisitor visitField(
                        int access, String name, String desc, String sig, Object value) {
                    fields.put(name, (access & Opcodes.ACC_FINAL) != 0);
                    return null;
                }
            }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException e) {
            // leave empty — treated as non-final
        }
        return fields;
    }
}

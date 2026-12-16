/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * One scanner over a test class's bytecode, shared by every annotation reader: it collects each
 * registered annotation's raw members — class-level and per method — and hands them to that
 * annotation's {@link AnnotationReader}. The scan is side-effect free (no warnings, no
 * interpretation); the consumers resolve method-over-class and the empty/omitted convention, so
 * adding an annotation adds a reader, not a visitor.
 */
public final class AnnotationScanner {

    private final Map<String, AnnotationReader<?>> byDescriptor;

    private AnnotationScanner(List<AnnotationReader<?>> readers) {
        this.byDescriptor = new LinkedHashMap<>();
        for (AnnotationReader<?> reader : readers) {
            byDescriptor.put(reader.descriptor(), reader);
        }
    }

    /**
     * Builds a scanner over the given readers.
     *
     * @param readers the readers whose annotations the scan collects
     * @return the scanner
     */
    public static AnnotationScanner of(AnnotationReader<?>... readers) {
        return new AnnotationScanner(List.of(readers));
    }

    /**
     * Scans one class's declaration annotations; {@code null} bytes yield an empty scan.
     *
     * @param classBytes the class's bytecode, or {@code null}
     * @return the scanned declarations
     */
    public ScannedClass scan(byte[] classBytes) {
        ScannedClass scanned = new ScannedClass();
        if (null == classBytes) {
            return scanned;
        }
        new ClassReader(classBytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String descriptor, boolean visible) {
                                return collector(descriptor, scanned::putClassLevel);
                            }

                            @Override
                            public MethodVisitor visitMethod(
                                    int access,
                                    String name,
                                    String descriptor,
                                    String signature,
                                    String[] exceptions) {
                                MethodDeclaration method = scanned.newMethod(name, descriptor);
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(
                                            String annotationDescriptor, boolean visible) {
                                        return collector(annotationDescriptor, method::add);
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return scanned;
    }

    private AnnotationVisitor collector(
            String descriptor, BiConsumer<AnnotationReader<?>, Object> sink) {
        AnnotationReader<?> reader = byDescriptor.get(descriptor);
        return null == reader ? null : new RawCollector(byDescriptor, reader, sink);
    }

    /**
     * Collects one occurrence's members generically, then delegates the typed mapping to its
     * reader. A repeatable annotation's container ({@code @Domains}) carries a nested array of the
     * repeated annotation; each nested occurrence is collected as its own declaration, so a method
     * carrying two {@code @Domain}s yields two declarations (contract P7.3).
     */
    private static final class RawCollector extends AnnotationVisitor {

        private final Map<String, AnnotationReader<?>> byDescriptor;
        private final AnnotationReader<?> reader;
        private final BiConsumer<AnnotationReader<?>, Object> sink;
        private final Map<String, Object> members = new LinkedHashMap<>();

        RawCollector(
                Map<String, AnnotationReader<?>> byDescriptor,
                AnnotationReader<?> reader,
                BiConsumer<AnnotationReader<?>, Object> sink) {
            super(Opcodes.ASM9);
            this.byDescriptor = byDescriptor;
            this.reader = reader;
            this.sink = sink;
        }

        @Override
        public void visit(String name, Object value) {
            members.put(name, value);
        }

        @Override
        public void visitEnum(String name, String descriptor, String value) {
            members.put(name, value);
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            List<String> values = new ArrayList<>();
            return new AnnotationVisitor(Opcodes.ASM9) {
                @Override
                public void visit(String itemName, Object value) {
                    values.add((String) value);
                }

                @Override
                public AnnotationVisitor visitAnnotation(String annotationName, String descriptor) {
                    // A nested annotation inside the container's array (the repeatable form):
                    // collect it as its own declaration through its own reader. The relocated ASM
                    // passes (null, descriptor) — the descriptor is the second parameter.
                    AnnotationReader<?> nestedReader = byDescriptor.get(descriptor);
                    return null == nestedReader ? NO_VALUE : new RawCollector(byDescriptor, nestedReader, sink);
                }

                @Override
                public void visitEnd() {
                    members.put(name, values.toArray(new String[0]));
                }
            };
        }

        @Override
        public void visitEnd() {
            sink.accept(reader, reader.read(new RawAnnotation(members)));
        }
    }

    private static final AnnotationVisitor NO_VALUE = new AnnotationVisitor(Opcodes.ASM9) {};
}

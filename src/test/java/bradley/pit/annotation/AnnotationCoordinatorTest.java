/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Opcodes;

/**
 * The coordinator's composition: it routes a result's owning tests' declarations to the handlers
 * (scanning each class once, cached) and collects their effects into the disposition. A marker
 * annotation stands in for a real one — the coordinator carries no annotation knowledge, so the
 * test supplies a trivial handler rather than depending on {@code @Stake}.
 */
class AnnotationCoordinatorTest {

    @Test
    void resolvesOwningTestsDeclarationsIntoTheDisposition() {
        // spec: P7.1#O1 — the coordinator is the mechanism a result's stake (and any later
        // annotation effect) flows through: owning tests resolve to declarations, the handler turns
        // them into the effect the consumer reads.
        AnnotationCoordinator coordinator = new AnnotationCoordinator(
                List.of(new MarkerHandler()), className -> classWithMarker());
        Disposition disposition = coordinator.resolve(
                List.of("com.example.T.[engine:junit]/[class:com.example.T]/[method:m()]"), "op");
        assertEquals(List.of("X"), disposition.of(String.class));
    }

    /** A handler whose declaration is a class-level {@code @Marker}'s value. */
    private static final class MarkerHandler implements TestAnnotationHandler<String> {

        @Override
        public AnnotationReader<String> reader() {
            return new MarkerReader();
        }

        @Override
        public String effective(
                ScannedClass classDeclarations, String className, String methodName, String paramDescriptor) {
            return classDeclarations.classLevel(String.class);
        }

        @Override
        public void decide(
                List<String> effectiveDeclarations, String operator, Disposition disposition) {
            for (String declaration : effectiveDeclarations) {
                disposition.add(declaration);
            }
        }
    }

    private static final class MarkerReader implements AnnotationReader<String> {

        @Override
        public String descriptor() {
            return "Lcom/example/Marker;";
        }

        @Override
        public Class<String> declarationType() {
            return String.class;
        }

        @Override
        public String read(RawAnnotation raw) {
            return raw.string("value");
        }
    }

    /** A class carrying a class-level {@code @Marker("X")} — read via ASM, no {@code @interface} needed. */
    private static byte[] classWithMarker() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        AnnotationVisitor ann = cw.visitAnnotation("Lcom/example/Marker;", false);
        ann.visit("value", "X");
        ann.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.junit.jupiter.api.Test;

/**
 * Heuristic type-role inference from real compiled bytecode (contract P8.6): one nested type per
 * §5 role, annotated with nested annotations whose simple names stand in for the framework's.
 */
@SuppressWarnings("UnusedVariable") // nested fixture types carry write-only fields on purpose
class TypeRoleClassifierTest {

    @Retention(RetentionPolicy.CLASS)
    @interface Component {}

    @Retention(RetentionPolicy.CLASS)
    @interface ConfigurationProperties {}

    @Retention(RetentionPolicy.CLASS)
    @interface Entity {}

    @Retention(RetentionPolicy.CLASS)
    @interface TestConfiguration {}

    @Retention(RetentionPolicy.CLASS)
    @interface Generated {}

    @Retention(RetentionPolicy.CLASS)
    @interface Bean {}

    @Retention(RetentionPolicy.CLASS)
    @interface Column {}

    @Retention(RetentionPolicy.CLASS)
    @interface JsonIgnore {}

    /** Plain service: unmarked and its field is read directly. */
    static class Plain {
        private int count;

        int value() {
            return count;
        }

        void set(int value) {
            count = value;
        }
    }

    @Component
    static class InjectBean {
        private int n;

        void set(int value) {
            n = value;
        }
    }

    @ConfigurationProperties
    static class ConfigHolder {
        private int timeout;

        void set(int value) {
            timeout = value;
        }
    }

    @Entity
    static class EntityRecord {
        private int quantity;
    }

    static class ColumnDto {
        @Column
        private int quantity;
    }

    static class JsonWrapped {
        @JsonIgnore
        String secret() {
            return "s";
        }
    }

    @TestConfiguration
    static class Wiring {
        private int retries;
    }

    static class ClockStub {}

    static class BeanProducer {
        @Bean
        int provide() {
            return 1;
        }
    }

    @Generated
    static class AnnotatedGenerated {}

    static class AccessorGenerated {
        static void access$000() {}
    }

    interface Box<T> {
        T get();
    }

    static class BridgeGenerated implements Box<String> {
        @Override
        public String get() {
            return "x";
        }
    }

    static class Opaque {
        private int hidden;

        void set(int value) {
            hidden = value;
        }
    }

    private static byte[] bytesOf(Class<?> type) throws IOException {
        String path = "/" + type.getName().replace('.', '/') + ".class";
        try (java.io.InputStream in = type.getResourceAsStream(path)) {
            if (null == in) {
                throw new IOException("no bytes for " + type.getName());
            }
            return in.readAllBytes();
        }
    }

    private static TypeRoleClassifier.Inference infer(Class<?> type) throws IOException {
        return TypeRoleClassifier.infer(bytesOf(type));
    }

    @Test
    void eachDesignRoleIsInferredWithItsMarkerReason() throws IOException {
        // spec: P8.6#O1 — one type per §5 role: the inferred role and a non-empty reason naming the
        // marker that matched.
        assertEquals(TypeRole.PLAIN_SERVICE, infer(Plain.class).role());
        assertTrue(infer(Plain.class).reason().contains("field read directly"),
                infer(Plain.class).reason());
        assertEquals(TypeRole.FRAMEWORK_BEAN, infer(InjectBean.class).role());
        assertEquals("annotated @Component", infer(InjectBean.class).reason());
        assertEquals(TypeRole.CONFIG_HOLDER, infer(ConfigHolder.class).role());
        assertEquals("annotated @ConfigurationProperties", infer(ConfigHolder.class).reason());
        assertEquals(TypeRole.ENTITY_RECORD, infer(EntityRecord.class).role());
        assertEquals("annotated @Entity", infer(EntityRecord.class).reason());
        assertEquals(TypeRole.TEST_DOUBLE, infer(Wiring.class).role());
        assertEquals("annotated @TestConfiguration", infer(Wiring.class).reason());
    }

    @Test
    void entityRecordDetectorsCoverMemberAnnotations() throws IOException {
        // spec: P8.6#O1 — a field or method carrying a mapping/serialisation member annotation
        // classifies the type as an entity/DTO record, naming the annotation.
        assertEquals(TypeRole.ENTITY_RECORD, infer(ColumnDto.class).role());
        assertEquals("member annotated @Column", infer(ColumnDto.class).reason());
        assertEquals(TypeRole.ENTITY_RECORD, infer(JsonWrapped.class).role());
        assertEquals("member annotated @JsonIgnore", infer(JsonWrapped.class).reason());
    }

    @Test
    void testDoubleWiringIsInferredFromNameAndBeanMethod() throws IOException {
        // spec: P8.6#O1 — a double-name suffix and a @Bean method are both wiring markers.
        assertEquals(TypeRole.TEST_DOUBLE, infer(ClockStub.class).role());
        assertEquals("name ends with Stub", infer(ClockStub.class).reason());
        assertEquals(TypeRole.TEST_DOUBLE, infer(BeanProducer.class).role());
        assertTrue(infer(BeanProducer.class).reason().contains("@Bean method provide"),
                infer(BeanProducer.class).reason());
    }

    @Test
    void generatedRoleIsInferredFromAnnotationAccessorAndBridge() throws IOException {
        // spec: P8.6#O4 — three generated markers: the @Generated annotation (naming the generating
        // annotation), a synthetic access$ method and a bridge method (no annotation to name).
        TypeRoleClassifier.Inference annotated = infer(AnnotatedGenerated.class);
        assertEquals(TypeRole.GENERATED, annotated.role());
        assertTrue(annotated.generatingAnnotation().endsWith("Generated"),
                annotated.generatingAnnotation());
        assertEquals("annotated @" + annotated.generatingAnnotation(), annotated.reason());

        TypeRoleClassifier.Inference accessor = infer(AccessorGenerated.class);
        assertEquals(TypeRole.GENERATED, accessor.role());
        assertEquals("synthetic accessor method access$000", accessor.reason());
        assertEquals(null, accessor.generatingAnnotation());

        TypeRoleClassifier.Inference bridge = infer(BridgeGenerated.class);
        assertEquals(TypeRole.GENERATED, bridge.role());
        assertTrue(bridge.reason().startsWith("synthetic bridge method "), bridge.reason());
        assertEquals(null, bridge.generatingAnnotation());
    }

    @Test
    void unclassifiableTypesRecordWhyAndAreNeverSilentlyClassified() throws IOException {
        // spec: P8.6#O3, P8.6#I1 — an unmarked type with no direct field read is unclassified with
        // the reason recorded; null bytes are unclassified too rather than an error.
        TypeRoleClassifier.Inference opaque = infer(Opaque.class);
        assertEquals(TypeRole.UNCLASSIFIED, opaque.role());
        assertEquals("no role markers; no direct field read in bytecode", opaque.reason());

        TypeRoleClassifier.Inference missing = TypeRoleClassifier.infer(null);
        assertEquals(TypeRole.UNCLASSIFIED, missing.role());
        assertEquals("class bytes unavailable", missing.reason());
    }

    @Test
    void annotationNamesAreReadBySimpleNameAndDottedName() {
        // spec: P8.6#I3 — the heuristic matches the annotation simple name whatever the package
        // (nested annotations included) and renders the dotted name for the relocation target.
        assertEquals("Component", TypeRoleClassifier.simpleNameOf(
                "Lorg/springframework/stereotype/Component;"));
        assertEquals("Generated", TypeRoleClassifier.simpleNameOf(
                "Lbradley/pit/TypeRoleClassifierTest$Generated;"));
        assertEquals("lombok.Generated",
                TypeRoleClassifier.dottedNameOf("Llombok/Generated;"));
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.FieldVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Heuristic type-role inference from class bytecode (DESIGN.md §5, contract P8.6): annotations on
 * the type and its members, the superclass, generated members ({@code access$}, bridges, a
 * {@code @Generated} annotation) and whether the type reads its own fields directly. No framework
 * dependency — annotation matching is by simple name, so the heuristic is framework-agnostic and
 * never silently binds to one vendor. First matching rule wins; no rule matching leaves the type
 * {@link TypeRole#UNCLASSIFIED} with the reason it was unclassifiable — default to mutate.
 */
public final class TypeRoleClassifier {

    private static final String RECORD_SUPER = "java/lang/Record";

    private static final String ANNOTATED_AT = "annotated @";

    private static final Set<String> ENTITY_ANNOTATIONS = Set.of("Entity", "Embeddable");

    private static final Set<String> MEMBER_ANNOTATIONS = Set.of(
            "Column", "Id", "EmbeddedId", "JsonProperty", "JsonIgnore", "JsonInclude", "JsonValue",
            "SerializedName");

    private static final Set<String> BEAN_ANNOTATIONS = Set.of(
            "Component", "Service", "Repository", "Controller", "RestController");

    private static final List<String> DOUBLE_SUFFIXES = List.of("Stub", "Fake", "Mock", "Double");

    private TypeRoleClassifier() {}

    /** The inferred role, why it was inferred, and the generated annotation when one named it. */
    public static final class Inference {

        private final TypeRole role;
        private final String reason;
        private final @Nullable String generatingAnnotation;

        private Inference(TypeRole role, String reason, @Nullable String generatingAnnotation) {
            this.role = role;
            this.reason = reason;
            this.generatingAnnotation = generatingAnnotation;
        }

        /**
         * The inferred role.
         *
         * @return the type role
         */
        public TypeRole role() {
            return role;
        }

        /**
         * Why this role was inferred (or why the type was unclassifiable).
         *
         * @return the inference reason
         */
        public String reason() {
            return reason;
        }

        /**
         * The dotted annotation that marked the type generated, or {@code null} when a synthetic
         * member did.
         *
         * @return the generating annotation, or {@code null}
         */
        public @Nullable String generatingAnnotation() {
            return generatingAnnotation;
        }
    }

    /**
     * Infers the role of one class from its bytes; {@code null} bytes are unclassifiable.
     *
     * @param classBytes the class's bytecode, or {@code null}
     * @return the inference
     */
    public static Inference infer(byte @Nullable [] classBytes) {
        if (null == classBytes) {
            return new Inference(TypeRole.UNCLASSIFIED, "class bytes unavailable", null);
        }
        Scan scan = scan(classBytes);
        for (Map.Entry<String, String> annotation : scan.classAnnotations.entrySet()) {
            if ("Generated".equals(annotation.getKey())) {
                return new Inference(
                        TypeRole.GENERATED, ANNOTATED_AT + annotation.getValue(),
                        annotation.getValue());
            }
        }
        for (MethodFact method : scan.methods) {
            for (Map.Entry<String, String> annotation : method.annotations.entrySet()) {
                if ("Generated".equals(annotation.getKey())) {
                    return new Inference(
                            TypeRole.GENERATED, ANNOTATED_AT + annotation.getValue(),
                            annotation.getValue());
                }
            }
        }
        for (MethodFact method : scan.methods) {
            if (method.name.startsWith("access$")) {
                return new Inference(
                        TypeRole.GENERATED, "synthetic accessor method " + method.name, null);
            }
        }
        for (MethodFact method : scan.methods) {
            if ((method.access & Opcodes.ACC_BRIDGE) != 0) {
                return new Inference(
                        TypeRole.GENERATED, "synthetic bridge method " + method.name, null);
            }
        }
        if (scan.classAnnotations.containsKey("ConfigurationProperties")) {
            return new Inference(
                    TypeRole.CONFIG_HOLDER, "annotated @ConfigurationProperties", null);
        }
        if (RECORD_SUPER.equals(scan.superName)) {
            return new Inference(TypeRole.ENTITY_RECORD, "extends java.lang.Record", null);
        }
        for (String annotation : scan.classAnnotations.keySet()) {
            if (ENTITY_ANNOTATIONS.contains(annotation)) {
                return new Inference(
                        TypeRole.ENTITY_RECORD, ANNOTATED_AT + annotation, null);
            }
        }
        for (String annotation : scan.fieldAnnotations) {
            if (MEMBER_ANNOTATIONS.contains(annotation)) {
                return new Inference(
                        TypeRole.ENTITY_RECORD, "member annotated @" + annotation, null);
            }
        }
        for (MethodFact method : scan.methods) {
            for (String annotation : method.annotations.keySet()) {
                if (MEMBER_ANNOTATIONS.contains(annotation)) {
                    return new Inference(
                            TypeRole.ENTITY_RECORD, "member annotated @" + annotation, null);
                }
            }
        }
        if (scan.classAnnotations.containsKey("TestConfiguration")) {
            return new Inference(TypeRole.TEST_DOUBLE, "annotated @TestConfiguration", null);
        }
        if (scan.classAnnotations.containsKey("Configuration")) {
            return new Inference(TypeRole.TEST_DOUBLE, "wiring: annotated @Configuration", null);
        }
        for (MethodFact method : scan.methods) {
            if (method.annotations.containsKey("Bean")) {
                return new Inference(
                        TypeRole.TEST_DOUBLE, "wiring: @Bean method " + method.name, null);
            }
        }
        String simpleName = simpleClassName(scan.internalName);
        for (String suffix : DOUBLE_SUFFIXES) {
            if (simpleName.endsWith(suffix)) {
                return new Inference(TypeRole.TEST_DOUBLE, "name ends with " + suffix, null);
            }
        }
        for (String annotation : scan.classAnnotations.keySet()) {
            if (BEAN_ANNOTATIONS.contains(annotation)) {
                return new Inference(
                        TypeRole.FRAMEWORK_BEAN, ANNOTATED_AT + annotation, null);
            }
        }
        if (!scan.directReads.isEmpty()) {
            return new Inference(
                    TypeRole.PLAIN_SERVICE, "no role markers; field read directly in bytecode", null);
        }
        return new Inference(
                TypeRole.UNCLASSIFIED, "no role markers; no direct field read in bytecode", null);
    }

    private static Scan scan(byte[] classBytes) {
        Scan scan = new Scan();
        new ClassReader(classBytes).accept(
                new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(
                            int version, int access, String name, String signature,
                            String superName, String[] interfaces) {
                        scan.internalName = name;
                        scan.superName = superName;
                    }

                    @Override
                    public AnnotationVisitor visitAnnotation(
                            String descriptor, boolean visible) {
                        scan.classAnnotations.put(simpleNameOf(descriptor), dottedNameOf(descriptor));
                        return null;
                    }

                    @Override
                    public FieldVisitor visitField(
                            int access, String name, String descriptor, String signature,
                            Object value) {
                        return new FieldVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String annotationDescriptor, boolean visible) {
                                scan.fieldAnnotations.add(simpleNameOf(annotationDescriptor));
                                return null;
                            }
                        };
                    }

                    @Override
                    public MethodVisitor visitMethod(
                            int access, String name, String descriptor, String signature,
                            String[] exceptions) {
                        MethodFact method = new MethodFact(name, access);
                        scan.methods.add(method);
                        return new MethodVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String annotationDescriptor, boolean visible) {
                                method.annotations.put(
                                        simpleNameOf(annotationDescriptor),
                                        dottedNameOf(annotationDescriptor));
                                return null;
                            }

                            @Override
                            public void visitFieldInsn(
                                    int opcode, String owner, String field, String description) {
                                if (opcode == Opcodes.GETFIELD) {
                                    scan.directReads.add(field);
                                }
                            }
                        };
                    }
                },
                ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return scan;
    }

    /** The annotation's simple name: {@code Lorg/springframework/Component;} → {@code Component}. */
    static String simpleNameOf(String descriptor) {
        String name = descriptor;
        if (name.startsWith("L")) {
            name = name.substring(1);
        }
        if (name.endsWith(";")) {
            name = name.substring(0, name.length() - 1);
        }
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        int dollar = name.lastIndexOf('$');
        if (dollar >= 0) {
            name = name.substring(dollar + 1);
        }
        return name;
    }

    /** The annotation's dotted name: {@code Llombok/Generated;} → {@code lombok.Generated}. */
    static String dottedNameOf(String descriptor) {
        String name = descriptor;
        if (name.startsWith("L")) {
            name = name.substring(1);
        }
        if (name.endsWith(";")) {
            name = name.substring(0, name.length() - 1);
        }
        return name.replace('/', '.');
    }

    private static String simpleClassName(String internalName) {
        int slash = internalName.lastIndexOf('/');
        String name = slash < 0 ? internalName : internalName.substring(slash + 1);
        int dollar = name.lastIndexOf('$');
        return dollar < 0 ? name : name.substring(dollar + 1);
    }

    private static final class MethodFact {
        private final String name;
        private final int access;
        private final Map<String, String> annotations = new LinkedHashMap<>();

        private MethodFact(String name, int access) {
            this.name = name;
            this.access = access;
        }
    }

    private static final class Scan {
        private String internalName = "";
        private @Nullable String superName;
        private final Map<String, String> classAnnotations = new LinkedHashMap<>();
        private final Set<String> fieldAnnotations = new LinkedHashSet<>();
        private final List<MethodFact> methods = new ArrayList<>();
        private final Set<String> directReads = new LinkedHashSet<>();
    }
}

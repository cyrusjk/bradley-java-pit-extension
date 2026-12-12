/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.RawAnnotation;
import bradley.pit.annotation.ScannedClass;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassWriter;
import org.pitest.reloc.asm.Opcodes;

/**
 * The {@code @Domain} read and resolve seam (contract P7.3): the scanner collects repeated
 * occurrences, the resolver applies method-over-class and the package union, and an empty name is
 * inert. Each test names the contract row it encodes — {@code P7.3#O<n>} — in its {@code spec:} line.
 */
class DomainResolverTest {

    private static final AnnotationScanner SCANNER =
            AnnotationScanner.of(new DomainReader(), new DomainsContainerReader());

    @Test
    void methodDomainIsReadFromBytecode() {
        // spec: P7.3#O1 — a method carrying @Domain("payments") yields that domain for the method.
        byte[] bytes = classWithMethodDomain("m", "payments");

        Set<String> domains = DomainResolver.declaration(SCANNER.scan(bytes), "m", null, Set.of());

        assertEquals(Set.of("payments"), domains);
    }

    @Test
    void repeatedDomainsAreCollected() {
        // spec: P7.3#O2 — a method carrying two @Domain occurrences yields both. javac collapses
        // them into one @Domains container; the scanner's nested-annotation path collects each.
        byte[] bytes = classWithRepeatedDomains("m", "payments", "critical");

        Set<String> domains = DomainResolver.declaration(SCANNER.scan(bytes), "m", null, Set.of());

        assertEquals(Set.of("payments", "critical"), domains);
    }

    @Test
    void methodOverridesClass() {
        // spec: P7.3#O5 — a method carrying its own domain overrides the class-level one.
        byte[] bytes = classWithClassAndMethodDomain("payments", "critical");

        Set<String> methodDomains = DomainResolver.declaration(SCANNER.scan(bytes), "m", null, Set.of());
        Set<String> otherMethodDomains = DomainResolver.declaration(SCANNER.scan(bytes), "other", null, Set.of());

        assertEquals(Set.of("critical"), methodDomains, "the method's own domain wins");
        assertEquals(Set.of("payments"), otherMethodDomains, "the class-level domain applies elsewhere");
    }

    @Test
    void packageDomainsUnionWithClass() {
        // spec: P7.3#O6 — a package-level domain unions with the class's results.
        byte[] bytes = classWithClassDomain("service");

        Set<String> domains = DomainResolver.declaration(
                SCANNER.scan(bytes), "m", null, Set.of("payments"));

        assertEquals(Set.of("payments", "service"), domains);
    }

    @Test
    void emptyDomainIsInert() {
        // spec: P7.3 Failure behaviour — an empty domain name is inert (filtered, never grouped).
        byte[] bytes = classWithMethodDomain("m", "");

        Set<String> domains = DomainResolver.declaration(SCANNER.scan(bytes), "m", null, Set.of());

        assertTrue(domains.isEmpty(), "an empty domain name is inert");
    }

    @Test
    void unannotatedMethodIsUngrouped() {
        // spec: P7.3#O4 — a method with no @Domain contributes no label.
        byte[] bytes = classWithMethodDomain("m", "payments");

        Set<String> domains = DomainResolver.declaration(SCANNER.scan(bytes), "other", null, Set.of());

        assertTrue(domains.isEmpty(), "an unannotated method is ungrouped");
    }

    // --- bytecode builders (ASM, no @interface needed) ---

    private static final String DOMAIN_DESCRIPTOR = "Lbradley/annotations/Domain;";
    private static final String DOMAINS_DESCRIPTOR = "Lbradley/annotations/Domains;";

    private static byte[] classWithMethodDomain(String methodName, String domain) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        AnnotationVisitor ann = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null)
                .visitAnnotation(DOMAIN_DESCRIPTOR, false);
        ann.visit("value", domain);
        ann.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithRepeatedDomains(String methodName, String... domains) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        // javac collapses N repeated @Domain into one @Domains container with a nested array.
        AnnotationVisitor container = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()V", null, null)
                .visitAnnotation(DOMAINS_DESCRIPTOR, false);
        AnnotationVisitor array = container.visitArray("value");
        for (String domain : domains) {
            AnnotationVisitor nested = array.visitAnnotation(DOMAIN_DESCRIPTOR, "Lbradley/annotations/Domain;");
            nested.visit("value", domain);
            nested.visitEnd();
        }
        array.visitEnd();
        container.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithClassDomain(String domain) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        AnnotationVisitor ann = cw.visitAnnotation(DOMAIN_DESCRIPTOR, false);
        ann.visit("value", domain);
        ann.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] classWithClassAndMethodDomain(String classDomain, String methodDomain) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "com/example/T", null, "java/lang/Object", null);
        AnnotationVisitor classAnn = cw.visitAnnotation(DOMAIN_DESCRIPTOR, false);
        classAnn.visit("value", classDomain);
        classAnn.visitEnd();
        AnnotationVisitor methodAnn = cw.visitMethod(Opcodes.ACC_PUBLIC, "m", "()V", null, null)
                .visitAnnotation(DOMAIN_DESCRIPTOR, false);
        methodAnn.visit("value", methodDomain);
        methodAnn.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
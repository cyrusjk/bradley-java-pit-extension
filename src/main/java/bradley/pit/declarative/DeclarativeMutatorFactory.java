/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.declarative;

import org.pitest.mutationtest.engine.gregor.AnnotationInfo;
import org.pitest.mutationtest.engine.gregor.BasicContext;
import org.pitest.mutationtest.engine.gregor.FieldInfo;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.FieldVisitor;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * {@code REMOVE_ANNOTATION}: remove a framework annotation that the annotation role catalogue marks
 * as a target, from a class, field, or method. One mutant per annotation site.
 */
public final class DeclarativeMutatorFactory implements MethodMutatorFactory {

    @Override
    public String getGloballyUniqueId() {
        return "bradley.REMOVE_ANNOTATION";
    }

    @Override
    public String getName() {
        return "remove annotation";
    }

    @Override
    public boolean skipAnnotation(final BasicContext context, final AnnotationInfo annotationInfo) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public AnnotationVisitor createForAnnotation(final BasicContext context,
            final AnnotationInfo annotationInfo, final AnnotationVisitor next) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public FieldVisitor createForField(final BasicContext context, final FieldInfo fieldInfo,
            final FieldVisitor fieldVisitor) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("not implemented");
    }
}

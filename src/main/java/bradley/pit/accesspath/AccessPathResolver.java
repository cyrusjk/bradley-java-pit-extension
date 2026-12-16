/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * The collection-seam access-path model (DESIGN.md §5, contract P8.6): infers each mutated type's
 * role from its bytes, resolves the mutated state's read fact over the analysed classes, and asks
 * the applicability matrix for the policy. One per run: the type-role scan is cached per class and
 * the field-read index is built once, lazily, on the first field-write query.
 *
 * <p>The read fact answers "does any analysed class read this field directly?" — the
 * "suppress if reflective" check for a framework bean, and the DEAD test for a plain or
 * unclassified type. The field name comes from the field-write operator's own description
 * ({@code removed the write to <field>} / {@code replaced the value written to <field> with its
 * default}); a description without a field name leaves the state read (no DEAD claim).
 */
public final class AccessPathResolver {

    private static final String REMOVED_PREFIX = "removed the write to ";
    private static final String REPLACED_PREFIX = "replaced the value written to ";
    private static final String REPLACED_SUFFIX = " with its default";

    private final Function<String, byte[]> classBytes;
    private final Collection<String> analysedClasses;
    private final Map<String, TypeRoleClassifier.Inference> inferences = new ConcurrentHashMap<>();
    private volatile @Nullable Set<String> fieldReads;

    /**
     * A resolver over the run's class bytes and analysed classes.
     *
     * @param classBytes supplies a class's bytes by name, or {@code null} when absent
     * @param analysedClasses the classes whose field reads are indexed
     */
    public AccessPathResolver(
            Function<String, byte[]> classBytes, Collection<String> analysedClasses) {
        this.classBytes = classBytes;
        this.analysedClasses = Set.copyOf(analysedClasses);
    }

    /**
     * The access-path decision for one mutant: its type's inferred role, its operator's matrix
     * column, the state's read fact and the matrix's policy with the recorded reason.
     *
     * @param className the mutated class's Java name
     * @param operatorId the mutant's operator id
     * @param description the operator's mutation description
     * @return the decision
     */
    public AccessPathDecision decide(String className, String operatorId, String description) {
        OperatorRole operatorRole = OperatorRole.of(operatorId);
        TypeRoleClassifier.Inference inference = inferences.computeIfAbsent(
                className, name -> TypeRoleClassifier.infer(classBytes.apply(name)));
        boolean stateRead = true;
        if (operatorRole == OperatorRole.FIELD_WRITE) {
            String field = fieldNameOf(description);
            if (null != field) {
                stateRead = reads().contains(className + "#" + field);
            }
        }
        return ApplicabilityMatrix.decide(
                inference.role(), inference.reason(), operatorRole, stateRead,
                inference.generatingAnnotation());
    }

    /**
     * The field name a field-write operator's description names, or {@code null} when the
     * description carries none.
     */
    static @Nullable String fieldNameOf(@Nullable String description) {
        if (null == description) {
            return null;
        }
        if (description.startsWith(REMOVED_PREFIX)) {
            return description.substring(REMOVED_PREFIX.length());
        }
        if (description.startsWith(REPLACED_PREFIX) && description.endsWith(REPLACED_SUFFIX)) {
            return description.substring(
                    REPLACED_PREFIX.length(), description.length() - REPLACED_SUFFIX.length());
        }
        return null;
    }

    /** Every field read directly (GETFIELD) by any analysed class, as {@code Class#field}. */
    private Set<String> reads() {
        Set<String> reads = fieldReads;
        if (null == reads) {
            synchronized (this) {
                reads = fieldReads;
                if (null == reads) {
                    reads = scanReads();
                    fieldReads = reads;
                }
            }
        }
        return reads;
    }

    private Set<String> scanReads() {
        Set<String> reads = new HashSet<>();
        for (String className : analysedClasses) {
            byte[] bytes = classBytes.apply(className);
            if (null == bytes) {
                continue;
            }
            new ClassReader(bytes).accept(
                    new ClassVisitor(Opcodes.ASM9) {
                        @Override
                        public MethodVisitor visitMethod(
                                int access, String methodName, String descriptor,
                                String signature, String[] exceptions) {
                            return new MethodVisitor(Opcodes.ASM9) {
                                @Override
                                public void visitFieldInsn(
                                        int opcode, String owner, String field, String desc) {
                                    if (opcode == Opcodes.GETFIELD) {
                                        reads.add(owner.replace('/', '.') + "#" + field);
                                    }
                                }
                            };
                        }
                    },
                    ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return reads;
    }
}

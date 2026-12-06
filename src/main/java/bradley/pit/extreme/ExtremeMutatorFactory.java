/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.extreme;

import bradley.pit.IntentAware;
import bradley.pit.MutatorIntent;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Type;

/**
 * Common body of the extreme-mutation factories: one id, selectable via {@code mutators=}. Each
 * concrete factory is one slice of the C6 constant lattice (void, boolean, numeric, empty-instance,
 * null); {@link #sliceOf} maps a return type to exactly one slice, so the five ids are disjoint and
 * a method yields one mutant. The body is replaced wholesale, so there is no site predicate and no
 * frame simulation — {@link ExtremeBody} registers the single mutant and emits the constant.
 */
abstract class ExtremeMutatorFactory implements MethodMutatorFactory, IntentAware {

    private final String id;
    private final String description;

    ExtremeMutatorFactory(final String id, final String description) {
        this.id = id;
        this.description = description;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        if (!ExtremeBody.eligible(methodInfo) || !matches(methodInfo)) {
            // Not this operator's slice: pass the delegate through untouched (null is equivalent, but
            // the package is @NullMarked, so a non-null pass-through avoids a spurious NullAway error).
            return methodVisitor;
        }
        return new ExtremeBody(this, context, methodInfo, methodVisitor, description);
    }

    @Override
    public String getGloballyUniqueId() {
        return id;
    }

    @Override
    public String getName() {
        return id;
    }

    @Override
    public String description() {
        return description;
    }

    @Override
    public MutatorIntent intent() {
        return MutatorIntent.SCREENING;
    }

    /** Does this method's return type belong to this operator's slice of the lattice? */
    abstract boolean matches(MethodInfo methodInfo);

    /** Emits the constant (nothing for {@code void}); the return instruction is emitted by the caller. */
    abstract void emitConstant(Type returnType, MethodVisitor mv);

    /** The five disjoint slices of the constant lattice. */
    enum Slice { VOID, BOOLEAN, ZERO, EMPTY, NULL }

    /** Which slice a return type belongs to; reference types are classified by internal name. */
    static Slice sliceOf(final Type returnType) {
        switch (returnType.getSort()) {
            case Type.VOID:
                return Slice.VOID;
            case Type.BOOLEAN:
                return Slice.BOOLEAN;
            case Type.BYTE: case Type.SHORT: case Type.INT: case Type.CHAR:
            case Type.LONG: case Type.FLOAT: case Type.DOUBLE:
                return Slice.ZERO;
            case Type.ARRAY:
                return Slice.NULL;
            case Type.OBJECT:
                return referenceSlice(returnType.getInternalName());
            default:
                return Slice.NULL;
        }
    }

    private static Slice referenceSlice(final String internalName) {
        switch (internalName) {
            case "java/lang/Boolean":
                return Slice.BOOLEAN;
            case "java/lang/Integer": case "java/lang/Long": case "java/lang/Float":
            case "java/lang/Double": case "java/lang/Short": case "java/lang/Byte":
            case "java/lang/Character":
                return Slice.ZERO;
            case "java/lang/String": case "java/util/Collection": case "java/util/List":
            case "java/util/Set": case "java/util/Map": case "java/util/Optional":
            case "java/util/OptionalInt": case "java/util/OptionalLong":
            case "java/util/OptionalDouble": case "java/util/stream/Stream":
            case "reactor/core/publisher/Mono": case "reactor/core/publisher/Flux":
            case "io/reactivex/rxjava3/core/Maybe": case "io/reactivex/rxjava3/core/Flowable":
                return Slice.EMPTY;
            default:
                return Slice.NULL;
        }
    }
}

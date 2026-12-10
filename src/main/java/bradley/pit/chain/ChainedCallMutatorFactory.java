/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.chain;

import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import bradley.pit.frame.RemoveCallBase;

/**
 * Common body of the chained-call removal factories. The site predicate is the type, not the name:
 * an instance call whose descriptor returns its own declaring (owner) type — the builder pattern is
 * the common case, but the rule also matches {@code String.toLowerCase}, {@code StringBuilder.append}
 * and immutable arithmetic, and it excludes static factories (no receiver to preserve) and any call
 * whose return type differs from its owner.
 */
abstract class ChainedCallMutatorFactory implements MethodMutatorFactory {

    private final String id;
    private final RemoveCallBase.Mode mode;

    ChainedCallMutatorFactory(final String id, final RemoveCallBase.Mode mode) {
        this.id = id;
        this.mode = mode;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new RemoveCallBase(this, context, methodInfo, methodVisitor, mode,
                ChainedCallMutatorFactory::matches, "removed the chained call");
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
        return "removed a chained method call"
                + (mode == RemoveCallBase.Mode.STRICT ? " and its argument" : "");
    }

    /** True for an instance call (not static) whose return type equals its declaring owner type. */
    static boolean matches(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        return opcode != Opcodes.INVOKESTATIC
                && !FLUENT_STAGE_OWNERS.contains(owner)
                && returnsOwner(owner, desc);
    }

    private static boolean returnsOwner(final String owner, final String desc) {
        final Type ret = Type.getReturnType(desc);
        return ret.getSort() == Type.OBJECT && owner.equals(ret.getInternalName());
    }

    /**
     * Fluent generic types whose stage methods are owned by dedicated operators (P2.1 stream,
     * P2.10 reactive). For them "same erased owner" does not imply "same element type":
     * {@code Stream.map}/{@code Flux.flatMap} return a {@code …<R>} of a different type parameter, so
     * removing the call changes the receiver's type — the exact unsoundness P2.3 O4 excludes, and a
     * match would duplicate the dedicated operators. The erased descriptor cannot tell a self-typed
     * builder from a type-changing stage, so these owners are carved out by name (the generic
     * resolution that would make it type-driven is deferred — P2.3 Non-goals).
     */
    private static final java.util.Set<String> FLUENT_STAGE_OWNERS = java.util.Set.of(
            "java/util/stream/Stream",
            "reactor/core/publisher/Flux",
            "reactor/core/publisher/Mono",
            "io/reactivex/rxjava3/core/Observable",
            "io/reactivex/rxjava3/core/Flowable",
            "akka/stream/javadsl/Source",
            "akka/stream/javadsl/Flow",
            "io/smallrye/mutiny/Multi");
}

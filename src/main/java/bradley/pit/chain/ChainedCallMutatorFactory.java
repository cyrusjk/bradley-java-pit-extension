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
        return opcode != Opcodes.INVOKESTATIC && returnsOwner(owner, desc);
    }

    private static boolean returnsOwner(final String owner, final String desc) {
        final Type ret = Type.getReturnType(desc);
        return ret.getSort() == Type.OBJECT && owner.equals(ret.getInternalName());
    }
}

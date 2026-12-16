/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.predicate;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import bradley.pit.frame.RemoveCallBase;

/**
 * {@code Predicate.and(x)}: the {@code and} clause is removed — the receiver becomes the result and
 * the argument's value is discarded. Contract: {@code docs/history/contracts/P2.8.md}.
 */
public final class RemovePredicateAndMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.REMOVE_PREDICATE_AND";

    private static final String OWNER = "java/util/function/Predicate";
    private static final String DESC = "(Ljava/util/function/Predicate;)Ljava/util/function/Predicate;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new RemoveCallBase(this, context, methodInfo, methodVisitor, RemoveCallBase.Mode.SWAP,
                RemovePredicateAndMutator::matches, "removed a Predicate.and clause");
    }

    @Override
    public String getGloballyUniqueId() {
        return ID;
    }

    @Override
    public String getName() {
        return ID;
    }

    @Override
    public String description() {
        return "removed a Predicate.and clause (the right operand no longer applies)";
    }

    static boolean matches(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        return opcode == Opcodes.INVOKEINTERFACE && itf && OWNER.equals(owner)
                && "and".equals(name) && DESC.equals(desc);
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.function.Consumer;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * {@code SWAP_PARAMS}: the last two arguments of a method call exchange values, when they share an
 * erased type and are not the same parameter.
 *
 * <p>The operand stack is simulated in order by {@link AbstractFrameMutator}, so a method whose shape
 * cannot be established yields no mutants and one diagnostic. The operator streams every instruction
 * to the delegate as it arrives and inserts the swap inline, so it never buffers the whole method and
 * does not collide with other mutators in the same run (see {@link RemoveCallBase} for the constraint
 * it was written to avoid). It keeps only a bounded window of the most recent instructions' identities
 * and depths, so the two argument expressions can still be compared to refuse the no-op {@code f(x, x)}
 * (P2.2 O3); an argument expression longer than the window degrades to emitting the swap, never to a
 * wrong refusal.
 */
public class SwapParamsBase extends AbstractFrameMutator {

    /** Upper bound on the lookbehind window for the {@code f(x, x)} refusal. */
    private static final int WINDOW = 256;

    public SwapParamsBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate) {
        super(factory, context, methodInfo, delegate);
    }

    /** Stream the instruction to the delegate, keeping a bounded copy for the argument comparison. */
    @Override
    protected void record(final String sig, final Consumer<MethodVisitor> replay) {
        tick();
        replay.accept(delegate);
        hold(new Ev(sig, replay, depth()));
    }

    private void hold(final Ev ev) {
        events.add(ev);
        if (events.size() > WINDOW) {
            events.remove(0);
        }
    }

    @Override
    public void visitCode() {
        record("code", MethodVisitor::visitCode);
    }

    @Override
    public void visitMaxs(final int stackSize, final int localsSize) {
        delegate.visitMaxs(stackSize, localsSize);
    }

    @Override
    public void visitEnd() {
        if (!shapeKnown) {
            warnSkipped();
        }
        delegate.visitEnd();
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        last = "invoke " + owner + "." + name + desc;
        tick();
        // Hold the call long enough to insert a SWAP before it, then replay it; the hold also puts it
        // in the lookbehind window for a later chained call's argument comparison.
        final Ev call = new Ev("M" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf), depth());
        hold(call);
        final int callIndex = events.size() - 1;
        simulateInvoke(opcode, desc);

        if (isSwappable(desc) && shapeKnown && !unknown && !sameParameter(callIndex, desc)
                && !isCommutative(owner, name)) {
            final MutationIdentifier id = register(
                    "swapped the last two arguments of " + owner + "." + name);
            if (context.shouldMutate(id)) {
                // The two argument values exchange places immediately before the call; the receiver
                // and any earlier argument are untouched below them.
                delegate.visitInsn(Opcodes.SWAP);
            }
        }
        call.replay.accept(delegate);
    }

    // ---------------------------------------------------------------- site decision

    /** A call is a candidate when it has two or more arguments whose last two are the same single-slot type. */
    private static boolean isSwappable(final String desc) {
        final Type[] args = Type.getArgumentTypes(desc);
        if (args.length < 2) {
            return false;
        }
        final Type last = args[args.length - 1];
        final Type secondLast = args[args.length - 2];
        return last.equals(secondLast) && last.getSize() == 1;
    }

    /**
     * True when the callee's result is symmetric in its two leading arguments, so swapping them is an
     * equivalent mutant. The well-known commutative JDK methods are skipped; a user-defined commutative
     * method (e.g. a {@code greatestCommonDivisor}) is still mutated unless added here later.
     */
    private static boolean isCommutative(final String owner, final String name) {
        if ("java/lang/Math".equals(owner)) {
            return "max".equals(name) || "min".equals(name);
        }
        return "java/util/Objects".equals(owner) && "equals".equals(name);
    }

    /** True when the last two argument expressions are byte-for-byte identical — {@code f(x, x)}. */
    private boolean sameParameter(final int callIndex, final String desc) {
        final Type[] args = Type.getArgumentTypes(desc);
        final int lastSize = args[args.length - 1].getSize();
        final int secondLastSize = args[args.length - 2].getSize();
        final int lastStart = argStart(callIndex, lastSize);
        final int secondLastStart = argStart(callIndex, lastSize + secondLastSize);
        if (lastStart < 0 || secondLastStart < 0) {
            return false;
        }
        final int lastLen = callIndex - lastStart;
        final int secondLen = lastStart - secondLastStart;
        if (lastLen != secondLen) {
            return false;
        }
        for (int i = 0; i < lastLen; i++) {
            if (!events.get(secondLastStart + i).sig.equals(events.get(lastStart + i).sig)) {
                return false;
            }
        }
        return true;
    }
}

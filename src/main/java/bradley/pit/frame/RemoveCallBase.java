/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.Locale;
import java.util.function.Consumer;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Shared body of the call-removal operators: one mutant per matched call site.
 *
 * <p>{@link Mode#SWAP} discards the stage's argument (if any) and leaves the receiver, so the stack
 * and every frame are unchanged in shape. {@link Mode#STRICT} also deletes the instructions that
 * produced the argument, so a side-effecting argument is not evaluated either.
 *
 * <p>Both modes stream to the delegate and mutate inline, so neither buffers the whole method and
 * delays a downstream mutator's instruction index (the "one buffering mutator per run" collision).
 * STRICT holds only a bounded window of the current argument expression — everything older streams —
 * and flushes it at the call site, deleting the argument when the site is the rewrite target.
 *
 * <p>Registration still happens during the visit, because PIT takes the source line and instruction
 * index from the state at that moment.
 */
public class RemoveCallBase extends AbstractFrameMutator {

    /** How much of the original call is removed. */
    public enum Mode { SWAP, STRICT }

    /** Upper bound on the argument-expression window STRICT holds before it must flush. */
    private static final int WINDOW = 256;

    private final Mode mode;
    private final CallMatcher matcher;
    private final String description;

    public RemoveCallBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final Mode mode,
            final CallMatcher matcher, final String description) {
        super(factory, context, methodInfo, delegate);
        this.mode = mode;
        this.matcher = matcher;
        this.description = description;
    }

    @Override
    protected void record(final String sig, final Consumer<MethodVisitor> replay) {
        // Streaming in SWAP mode: the swap needs no lookbehind, so it never buffers at all.
        if (mode == Mode.SWAP) {
            replay.accept(delegate);
            return;
        }
        // STRICT: hold a bounded window of the argument expression, streaming the oldest once it
        // grows past the bound.
        events.add(new Ev(sig, replay, depth()));
        while (events.size() > WINDOW) {
            events.remove(0).replay.accept(delegate);
        }
    }

    @Override
    public void visitCode() {
        record("code", MethodVisitor::visitCode);
    }

    @Override
    public void visitMaxs(final int stackSize, final int localsSize) {
        if (mode == Mode.SWAP) {
            delegate.visitMaxs(stackSize, localsSize);
            return;
        }
        // STRICT holds the argument expression, so the writer must not see a maximum before the
        // held instructions are flushed at visitEnd.
        this.maxStack = stackSize;
        this.maxLocals = localsSize;
    }

    @Override
    public void visitEnd() {
        if (mode == Mode.SWAP) {
            if (!shapeKnown) {
                warnSkipped();
            }
            delegate.visitEnd();
            return;
        }
        flushAll();
        delegate.visitMaxs(maxStack, maxLocals);
        delegate.visitEnd();
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        last = "invoke " + owner + "." + name + desc;
        final boolean site = matcher.matches(opcode, owner, name, desc, itf);

        if (site && mode == Mode.SWAP && shapeKnown && !unknown) {
            final MutationIdentifier id = context.registerMutation(factory, describe());
            if (context.shouldMutate(id)) {
                emitSwap(desc);
                simulateInvoke(opcode, desc);
                return;
            }
            record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                    mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
            simulateInvoke(opcode, desc);
            return;
        }

        record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
        final int eventIndex = events.size() - 1;
        simulateInvoke(opcode, desc);

        if (site && shapeKnown && !unknown && mode == Mode.STRICT) {
            // A label inside the range is only a problem if something jumps *to* it: deleting a range
            // a jump can enter midway leaves the stack as the jump expects it to be nowhere. Labels
            // that merely mark a position are replayed, not deleted.
            final int from = argStart(eventIndex, argSlots(desc));
            if (from < 0 || jumpsInto(from, eventIndex)) {
                // Refused at registration, not at emission: a registered mutation that emits the
                // original instruction is reported by PIT as a mutant that does nothing.
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the argument spans a jump target, so deleting it would"
                                + " break the method; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName()));
                flushAll();
                return;
            }
            final MutationIdentifier id = context.registerMutation(factory, describe());
            if (context.shouldMutate(id)) {
                emitMutated(from, eventIndex);
            } else {
                flushAll();
            }
        }
    }

    /** Emit the window up to the argument's start, then delete the argument and the call itself. */
    private void emitMutated(final int from, final int eventIndex) {
        for (int i = 0; i < from; i++) {
            events.get(i).replay.accept(delegate);
        }
        for (int i = from; i <= eventIndex; i++) {
            if (null != events.get(i).label) {
                events.get(i).replay.accept(delegate);
            }
        }
        events.subList(0, eventIndex + 1).clear();
    }

    /** Emit every held instruction and empty the window. */
    private void flushAll() {
        for (final Ev ev : events) {
            ev.replay.accept(delegate);
        }
        events.clear();
    }

    private String describe() {
        return description;
    }

    private boolean jumpsInto(final int from, final int to) {
        for (int j = from + 1; j < to; j++) {
            final org.pitest.reloc.asm.Label label = events.get(j).label;
            if (null != label && (jumpTargets.contains(label) || handlers.contains(label))) {
                return true;
            }
        }
        return false;
    }

    /** Swap emission: discard the argument(s) and leave the receiver; a zero-argument stage emits nothing. */
    private void emitSwap(final String desc) {
        final Type[] args = Type.getArgumentTypes(desc);
        // The arguments sit above the receiver on the operand stack, last argument on top. Pop each in
        // reverse, sized by its own width: long/double occupy two slots (POP2), everything else one
        // (POP). A single POP/POP2 reaches only one- and two-slot calls; a call whose arguments span
        // three or more slots (set(long, int), three references) must drop them one at a time or the
        // stray slots stay under the receiver and the method fails verification.
        for (int i = args.length - 1; i >= 0; i--) {
            delegate.visitInsn(args[i].getSize() == 2 ? Opcodes.POP2 : Opcodes.POP);
        }
    }

    private static int argSlots(final String desc) {
        int slots = 0;
        for (final Type t : Type.getArgumentTypes(desc)) {
            slots += t.getSize();
        }
        return slots;
    }
}

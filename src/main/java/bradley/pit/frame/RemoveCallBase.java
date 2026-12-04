/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;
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
 * <p>Registration still happens during the visit, because PIT takes the source line and instruction
 * index from the state at that moment. A defect discovered at a join therefore only suppresses the
 * sites that come after it; a site registered earlier keeps its identity but is emitted unmutated.
 */
public class RemoveCallBase extends AbstractFrameMutator {

    /** How much of the original call is removed. */
    public enum Mode { SWAP, STRICT }

    private static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    private final Mode mode;
    private final CallMatcher matcher;
    private final String description;
    private final List<Site> sites = new java.util.ArrayList<>();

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
        // Streaming, not buffered, in SWAP mode. PIT wraps each mutator in its own instruction
        // counter, so a buffering mutator replays instructions through the next mutator and inflates
        // the counter. Two chained buffers then disagree about an instruction's index, and PIT
        // reports RUN_ERROR. The swap needs no lookbehind, so it never buffers at all.
        if (mode == Mode.SWAP) {
            replay.accept(delegate);
            return;
        }
        super.record(sig, replay);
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
        // Held back: the writer must not see a maximum before it has seen the instructions, and the
        // instructions only reach it once the whole method has been buffered.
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
        emit();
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
                return;
            }
            final MutationIdentifier id = context.registerMutation(factory, describe());
            sites.add(new Site(eventIndex, context.shouldMutate(id), argSlots(desc)));
        }
    }

    private void warnSkipped() {
        LOG.warning(String.format(Locale.ROOT,
                "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                context.getClassInfo().getName(), methodInfo.getName(),
                null == why ? "the stack shape could not be established" : why));
    }

    private static final class Site {
        private final int event;
        private final boolean mutate;
        private final int argSlots;

        Site(final int event, final boolean mutate, final int argSlots) {
            this.event = event;
            this.mutate = mutate;
            this.argSlots = argSlots;
        }
    }

    private void emit() {
        if (!shapeKnown) {
            warnSkipped();
            replayAll();
            return;
        }

        final Map<Integer, Site> byEvent = new HashMap<>();
        for (final Site site : sites) {
            if (site.mutate) {
                byEvent.put(site.event, site);
            }
        }

        // Decided before emitting: a deletion range starts before the site, so it cannot be applied
        // once the earlier instructions have already been written.
        final java.util.Set<Integer> deleted = new java.util.HashSet<>();
        for (final Map.Entry<Integer, Site> entry : byEvent.entrySet()) {
            final int index = entry.getKey();
            final int from = argStart(index, entry.getValue().argSlots);
            if (from < 0) {
                continue;
            }
            for (int j = from; j <= index; j++) {
                deleted.add(j);
            }
        }

        for (int i = 0; i < events.size(); i++) {
            if (deleted.contains(i)) {
                if (null != events.get(i).label) {
                    events.get(i).replay.accept(delegate);
                }
                continue;
            }
            events.get(i).replay.accept(delegate);
        }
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

    private String describe() {
        return description;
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

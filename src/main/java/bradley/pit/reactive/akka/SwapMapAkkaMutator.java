/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive.akka;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

import bradley.pit.frame.AbstractFrameMutator;

/**
 * Swaps {@code flatMapConcat(Function)} ⇄ {@code flatMapMerge(int, Function)} on Akka Streams
 * {@code Source}/{@code Flow} — an arity-changing swap. See {@code docs/contracts/P2.12.md}.
 */
public final class SwapMapAkkaMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP_AKKA";

    private static final String SOURCE = "akka/stream/javadsl/Source";
    private static final String FLOW = "akka/stream/javadsl/Flow";
    private static final String CONCAT_SRC = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String MERGE_SRC = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String CONCAT_FLOW = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";
    private static final String MERGE_FLOW = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapMapAkkaVisitor(this, context, methodInfo, methodVisitor);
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
        return "swapped an Akka Streams flattening combinator (flatMapConcat/flatMapMerge) for the other";
    }

    /** +1 to insert the leading {@code int} (concat→merge), -1 to drop it (merge→concat), 0 to skip. */
    private static int direction(final int opcode, final String owner, final String name,
            final String desc) {
        if (opcode != Opcodes.INVOKEVIRTUAL) {
            return 0;
        }
        final boolean src = SOURCE.equals(owner);
        final boolean flw = FLOW.equals(owner);
        if (!src && !flw) {
            return 0;
        }
        if ("flatMapConcat".equals(name)) {
            return (src && CONCAT_SRC.equals(desc)) || (flw && CONCAT_FLOW.equals(desc)) ? 1 : 0;
        }
        if ("flatMapMerge".equals(name)) {
            return (src && MERGE_SRC.equals(desc)) || (flw && MERGE_FLOW.equals(desc)) ? -1 : 0;
        }
        return 0;
    }

    private static String mergeDesc(final String owner) {
        return SOURCE.equals(owner) ? MERGE_SRC : MERGE_FLOW;
    }

    private static String concatDesc(final String owner) {
        return SOURCE.equals(owner) ? CONCAT_SRC : CONCAT_FLOW;
    }

    /** Buffered: locates the leading {@code int} argument's extent to insert or drop it. */
    private static final class SwapMapAkkaVisitor extends AbstractFrameMutator {

        private static final Logger LOG = Logger.getLogger("bradley.pit.reactive.akka");

        private final List<Site> sites = new ArrayList<>();
        private boolean needsExtraSlot;

        SwapMapAkkaVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodInfo methodInfo, final MethodVisitor delegate) {
            super(factory, context, methodInfo, delegate);
        }

        @Override
        public void visitCode() {
            record("code", MethodVisitor::visitCode);
        }

        @Override
        public void visitMaxs(final int maxStack, final int maxLocals) {
            this.maxStack = maxStack;
            this.maxLocals = maxLocals;
        }

        @Override
        public void visitEnd() {
            emit();
            // The insert direction pushes one extra slot at its site's peak.
            delegate.visitMaxs(needsExtraSlot ? maxStack + 1 : maxStack, maxLocals);
            delegate.visitEnd();
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            last = "invoke " + owner + "." + name + desc;
            record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                    mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
            final int eventIndex = events.size() - 1;
            simulateInvoke(opcode, desc);

            final int dir = direction(opcode, owner, name, desc);
            if (dir == 0 || !shapeKnown || unknown) {
                return;
            }
            // The Function is the trailing single-slot argument; the int is the single slot below it.
            final int funcStart = argStart(eventIndex, 1);
            if (funcStart < 0) {
                return;
            }
            final int intStart = dir < 0 ? argStart(eventIndex, 2) : -1;
            if (dir < 0 && (intStart < 0 || jumpsInto(intStart, funcStart))) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the parallelism argument spans a jump target, so it"
                                + " cannot be dropped cleanly; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName()));
                return;
            }
            final String newName = dir > 0 ? "flatMapMerge" : "flatMapConcat";
            final String newDesc = dir > 0 ? mergeDesc(owner) : concatDesc(owner);
            final MutationIdentifier id = context.registerMutation(factory,
                    "swapped " + name + " for " + newName);
            sites.add(new Site(eventIndex, dir, intStart, funcStart, owner, newName, newDesc,
                    context.shouldMutate(id)));
        }

        private void emit() {
            if (!shapeKnown) {
                warnSkipped();
                replayAll();
                return;
            }
            final Set<Integer> deleted = new HashSet<>();
            final Map<Integer, Site> insertions = new HashMap<>();
            final Map<Integer, Site> rewrites = new HashMap<>();
            for (final Site site : sites) {
                if (!site.mutate) {
                    continue;
                }
                rewrites.put(site.event, site);
                if (site.dir < 0) {
                    // Delete only the int's instructions; the Function (from funcStart) stays.
                    for (int j = site.intStart; j < site.funcStart; j++) {
                        deleted.add(j);
                    }
                } else {
                    insertions.put(site.funcStart, site);
                    needsExtraSlot = true;
                }
            }
            for (int i = 0; i < events.size(); i++) {
                if (deleted.contains(i)) {
                    if (labelOf(i) != null) {
                        replayOne(i);
                    }
                    continue;
                }
                if (insertions.containsKey(i)) {
                    delegate.visitInsn(Opcodes.ICONST_1);
                }
                final Site site = rewrites.get(i);
                if (site != null) {
                    delegate.visitMethodInsn(Opcodes.INVOKEVIRTUAL, site.owner, site.newName,
                            site.newDesc, false);
                } else {
                    replayOne(i);
                }
            }
        }

        private boolean jumpsInto(final int from, final int to) {
            for (int j = from; j < to; j++) {
                final Label label = labelOf(j);
                if (label != null && (jumpTargets.contains(label) || handlers.contains(label))) {
                    return true;
                }
            }
            return false;
        }

        private void warnSkipped() {
            LOG.warning(String.format(Locale.ROOT,
                    "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                    context.getClassInfo().getName(), methodInfo.getName(),
                    null == why ? "the stack shape could not be established" : why));
        }

        private static final class Site {
            final int event;
            final int dir; // +1 insert int, -1 drop int
            final int intStart; // first instruction of the int argument (drop only)
            final int funcStart; // first instruction of the Function argument (both)
            final String owner;
            final String newName;
            final String newDesc;
            final boolean mutate;

            Site(final int event, final int dir, final int intStart, final int funcStart,
                    final String owner, final String newName, final String newDesc,
                    final boolean mutate) {
                this.event = event;
                this.dir = dir;
                this.intStart = intStart;
                this.funcStart = funcStart;
                this.owner = owner;
                this.newName = newName;
                this.newDesc = newDesc;
                this.mutate = mutate;
            }
        }
    }
}

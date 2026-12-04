/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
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
 * <p>The method is buffered and its operand stack simulated in order by {@link AbstractFrameMutator},
 * so a method whose shape cannot be established yields no mutants and one diagnostic. The buffer also
 * records each instruction's identity, so the two argument expressions can be compared to refuse the
 * no-op {@code f(x, x)}.
 */
public class SwapParamsBase extends AbstractFrameMutator {

    private static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    private final List<Site> sites = new ArrayList<>();

    public SwapParamsBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate) {
        super(factory, context, methodInfo, delegate);
    }

    @Override
    public void visitCode() {
        record("code", MethodVisitor::visitCode);
    }

    @Override
    public void visitMaxs(final int stackSize, final int localsSize) {
        this.maxStack = stackSize;
        this.maxLocals = localsSize;
    }

    @Override
    public void visitEnd() {
        emit();
        delegate.visitMaxs(maxStack, maxLocals);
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

        if (isSwappable(desc) && shapeKnown && !unknown && !sameParameter(eventIndex, desc)) {
            final MutationIdentifier id = context.registerMutation(factory,
                    "swapped the last two arguments of " + owner + "." + name);
            sites.add(new Site(eventIndex, context.shouldMutate(id)));
        }
    }

    private static final class Site {
        private final int event;
        private final boolean mutate;

        Site(final int event, final boolean mutate) {
            this.event = event;
            this.mutate = mutate;
        }
    }

    private void emit() {
        if (!shapeKnown) {
            LOG.warning(String.format(Locale.ROOT,
                    "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                    context.getClassInfo().getName(), methodInfo.getName(),
                    null == why ? "the stack shape could not be established" : why));
            replayAll();
            return;
        }

        final Map<Integer, Site> byEvent = new HashMap<>();
        for (final Site site : sites) {
            if (site.mutate) {
                byEvent.put(site.event, site);
            }
        }

        for (int i = 0; i < events.size(); i++) {
            final Site site = byEvent.get(i);
            if (null != site) {
                // Insert a SWAP immediately before the call: the two argument values exchange places,
                // the receiver and every earlier argument are untouched below them.
                delegate.visitInsn(Opcodes.SWAP);
            }
            events.get(i).replay.accept(delegate);
        }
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

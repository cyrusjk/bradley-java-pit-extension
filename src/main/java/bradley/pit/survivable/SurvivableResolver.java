/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Reads {@code @Survivable} from test bytecode and decides whether a mutant result leaves the
 * run's totals (contract P7.2). Exclusion is a verdict-free pure function of operator scope:
 * omitted {@code mutators} is the blanket form (every operator leaves), an explicitly empty array
 * is inert (discarded as absent, warned about), and a listed array covers only its names
 * (bare-name matching, as {@code @Stake}). Method-level overrides class-level; with no annotation
 * at the element or its class, nothing is excluded.
 */
public final class SurvivableResolver {

    private static final String SURVIVABLE_DESCRIPTOR = "Lbradley/annotations/Survivable;";

    private static final Logger LOG = Logger.getLogger("bradley.pit.survivable");

    private SurvivableResolver() {}

    /**
     * Whether a mutant result for {@code operator} at {@code methodName} leaves the run's totals.
     * The method's {@code @Survivable} scope if present, else the declaring class's, else false.
     */
    public static boolean excludedFromTotals(
            byte[] testClassBytes, String methodName, String operator) {
        Scope[] classScope = {null};
        Scope[] methodScope = {null};
        int[] matches = {0};
        new ClassReader(testClassBytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String descriptor, boolean visible) {
                                return SURVIVABLE_DESCRIPTOR.equals(descriptor)
                                        ? new ScopeVisitor(
                                                scope -> classScope[0] = scope, "class-level")
                                        : null;
                            }

                            @Override
                            public MethodVisitor visitMethod(
                                    int access,
                                    String name,
                                    String descriptor,
                                    String signature,
                                    String[] exceptions) {
                                if (!methodName.equals(name)) {
                                    return null;
                                }
                                matches[0]++;
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(
                                            String desc, boolean visible) {
                                        return SURVIVABLE_DESCRIPTOR.equals(desc)
                                                ? new ScopeVisitor(
                                                        scope -> methodScope[0] = scope,
                                                        "method " + name)
                                                : null;
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        Scope scope = matches[0] == 1 && null != methodScope[0] ? methodScope[0] : classScope[0];
        return null != scope && scope.covers(operator);
    }

    /** The operator's bare name — everything after the last {@code '.'} (e.g. {@code SWAP_PARAMS}). */
    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }

    /** One {@code @Survivable}'s effective scope once the omitted/empty convention is applied. */
    private static final class Scope {

        private final boolean blanket;
        private final Set<String> names;

        Scope(boolean blanket, Set<String> names) {
            this.blanket = blanket;
            this.names = names;
        }

        boolean covers(String operator) {
            return blanket || names.contains(operator) || names.contains(simpleNameOf(operator));
        }
    }

    /**
     * Collects one {@code @Survivable}'s {@code mutators} array; an explicitly empty array is
     * discarded as absent (with a warning), the omitted form becomes the blanket scope.
     */
    private static final class ScopeVisitor extends AnnotationVisitor {

        private final Consumer<Scope> onComplete;
        private final String location;
        private boolean mutatorsSeen = false;
        private Set<String> names = Set.of();

        ScopeVisitor(Consumer<Scope> onComplete, String location) {
            super(Opcodes.ASM9);
            this.onComplete = onComplete;
            this.location = location;
        }

        @Override
        public AnnotationVisitor visitArray(String name) {
            if (!"mutators".equals(name)) {
                return null;
            }
            mutatorsSeen = true;
            return new AnnotationVisitor(Opcodes.ASM9) {
                private final List<String> values = new ArrayList<>();

                @Override
                public void visit(String valueName, Object value) {
                    values.add((String) value);
                }

                @Override
                public void visitEnd() {
                    names = Set.copyOf(values);
                }
            };
        }

        @Override
        public void visitEnd() {
            if (mutatorsSeen && names.isEmpty()) {
                // Ruled 2026-12-11 (P7.2): an explicitly empty mutators array means NONE — treated
                // as absent (omitted stays the blanket form), and the likely user error is warned.
                LOG.warning(location + " @Survivable: mutators array is empty — no mutators set, so "
                        + "the annotation applies to no operator and is treated as absent; omit "
                        + "mutators to apply to all operators");
                return;
            }
            onComplete.accept(new Scope(!mutatorsSeen, names));
        }
    }
}

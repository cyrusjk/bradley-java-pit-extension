/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Logger;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Reads {@code @Stake} from test bytecode and resolves a finding's significance (contract P7.1).
 * Read is a report-time concern: the listener reaches test bytes via
 * {@code ReportOptions.getClassPath()}, so no custom {@code TestPlugin} is required.
 */
public final class StakeResolver {

    private static final String STAKE_DESCRIPTOR = "Lbradley/annotations/Stake;";

    private static final Logger LOG = Logger.getLogger("bradley.pit.stake");

    private StakeResolver() {}

    /**
     * The effective stake for a test method: the method's {@code @Stake} if present, else the
     * declaring class's, else {@link Stake#normal()}. Method-level overrides class-level.
     */
    public static Stake read(byte[] testClassBytes, String methodName) {
        return read(testClassBytes, methodName, null);
    }

    /**
     * Reads the stake for {@code methodName}, disambiguating overloads by {@code paramDescriptor} (a
     * JVM parameter descriptor such as {@code "()"} or {@code "(I)"}). With a {@code null}
     * {@code paramDescriptor} the method is matched by name alone; an ambiguous name then falls back
     * to the class-level stake rather than aborting the report.
     */
    public static Stake read(byte[] testClassBytes, String methodName, String paramDescriptor) {
        Stake[] classStake = {null};
        Stake[] methodStake = {null};
        int[] matches = {0};
        new ClassReader(testClassBytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String descriptor, boolean visible) {
                                return STAKE_DESCRIPTOR.equals(descriptor)
                                        ? new CollectingVisitor(stake -> classStake[0] = stake, "class-level")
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
                                if (paramDescriptor != null && !descriptor.startsWith(paramDescriptor)) {
                                    return null;
                                }
                                matches[0]++;
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(
                                            String desc, boolean visible) {
                                        return STAKE_DESCRIPTOR.equals(desc)
                                                ? new CollectingVisitor(
                                                        stake -> methodStake[0] = stake, "method " + name)
                                                : null;
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (matches[0] == 1 && null != methodStake[0]) {
            return methodStake[0];
        }
        return null != classStake[0] ? classStake[0] : Stake.normal();
    }

    /**
     * A finding's stake from the stakes of the tests that own the mutant: the maximum-level stake
     * among those that apply to {@code operator}. A stake applies when its {@code mutators} is empty
     * (the omitted/blanket form) or contains the operator. An explicitly empty annotation array never
     * reaches here — the reader discards it as absent and warns. No applicable stake resolves to
     * {@link Stake#normal()}.
     */
    public static Stake resolve(Collection<Stake> owningStakes, String operator) {
        Stake max = null;
        // Sort for a stable tie-break: a collection built by ASM traversal has no guaranteed order, so
        // two stakes at the same level would resolve by discovery order (P7.1 determinism). Sorting by
        // level then text makes the same annotations always pick the same stake.
        List<Stake> ordered = new ArrayList<>(owningStakes);
        ordered.sort(Comparator.comparing(Stake::level).thenComparing(Stake::text));
        for (Stake stake : ordered) {
            if (stake.mutators().isEmpty()
                    || stake.mutators().contains(operator)
                    || stake.mutators().contains(simpleNameOf(operator))) {
                if (null == max || stake.level().compareTo(max.level()) > 0) {
                    max = stake;
                }
            }
        }
        return null == max ? Stake.normal() : max;
    }

    /** The operator's bare name — everything after the last {@code '.'} (e.g. {@code SWAP_PARAMS}). */
    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }

    /** Whether any finding's level fails the build — a {@link StakeLevel#CRITICAL} finding. */
    public static boolean failsBuild(Collection<StakeLevel> findingLevels) {
        return findingLevels.contains(StakeLevel.CRITICAL);
    }

    /**
     * The effective stake for a killing/covering test, read from its identifier (PIT's test
     * description: {@code className.[engine:…]/[class:…]/[method:…()]}). A test whose class bytes are
     * absent contributes {@link Stake#normal()}.
     */
    public static Stake ofTest(String testIdentifier, Function<String, byte[]> classBytes) {
        byte[] bytes = classBytes.apply(classNameOf(testIdentifier));
        return null == bytes ? Stake.normal()
                : read(bytes, methodNameOf(testIdentifier), paramDescriptorOf(testIdentifier));
    }

    /** The class name of a PIT/JUnit test identifier (everything before the {@code .[engine:} segment). */
    public static String classNameOf(String identifier) {
        int engine = identifier.indexOf(".[engine:");
        return engine < 0 ? identifier : identifier.substring(0, engine);
    }

    /** The method name of a PIT/JUnit test identifier's {@code [method:…]} segment (parameters stripped). */
    public static String methodNameOf(String identifier) {
        String segment = methodSegmentOf(identifier);
        if (segment == null) {
            return "";
        }
        int open = segment.indexOf('(');
        return open < 0 ? segment : segment.substring(0, open);
    }

    /** The {@code [method:…]} segment of a PIT/JUnit identifier, or {@code null} when absent. */
    private static String methodSegmentOf(String identifier) {
        String prefix = "[method:";
        int start = identifier.indexOf(prefix);
        if (start < 0) {
            return null;
        }
        start += prefix.length();
        int end = identifier.indexOf(']', start);
        return end < 0 ? identifier.substring(start) : identifier.substring(start, end);
    }

    /**
     * The method segment's parameter types as a JVM parameter descriptor ({@code "()"}, {@code "(I)"}),
     * or {@code null} when the segment carries no parameter list.
     */
    private static String paramDescriptorOf(String identifier) {
        String segment = methodSegmentOf(identifier);
        if (segment == null) {
            return null;
        }
        int open = segment.indexOf('(');
        int close = segment.lastIndexOf(')');
        if (open < 0 || close <= open) {
            return null;
        }
        String params = segment.substring(open + 1, close);
        StringBuilder descriptor = new StringBuilder("(");
        if (!params.isEmpty()) {
            for (String type : params.split(",", -1)) {
                descriptor.append(typeDescriptor(type));
            }
        }
        descriptor.append(')');
        return descriptor.toString();
    }

    /** An erased type name ({@code int}, {@code java.lang.String}, {@code int[]}) as a JVM type descriptor. */
    private static String typeDescriptor(String type) {
        int dims = 0;
        String baseType = type;
        while (baseType.endsWith("[]")) {
            dims++;
            baseType = baseType.substring(0, baseType.length() - 2);
        }
        String base;
        switch (baseType) {
            case "void": base = "V"; break;
            case "boolean": base = "Z"; break;
            case "byte": base = "B"; break;
            case "char": base = "C"; break;
            case "short": base = "S"; break;
            case "int": base = "I"; break;
            case "long": base = "J"; break;
            case "float": base = "F"; break;
            case "double": base = "D"; break;
            default: base = "L" + baseType.replace('.', '/') + ";";
        }
        StringBuilder descriptor = new StringBuilder();
        for (int i = 0; i < dims; i++) {
            descriptor.append('[');
        }
        return descriptor.append(base).toString();
    }

    /** Collects the members of one {@code @Stake} annotation into a {@link Stake} on {@code visitEnd}. */
    private static final class CollectingVisitor extends AnnotationVisitor {

        private final Consumer<Stake> onComplete;
        private final String location;
        private StakeLevel level = StakeLevel.NORMAL;
        private boolean mutatorsSeen = false;
        private Set<String> mutators = Set.of();
        private String text = "";

        CollectingVisitor(Consumer<Stake> onComplete, String location) {
            super(Opcodes.ASM9);
            this.onComplete = onComplete;
            this.location = location;
        }

        @Override
        public void visit(String name, Object value) {
            if ("text".equals(name)) {
                text = (String) value;
            }
        }

        @Override
        public void visitEnum(String name, String descriptor, String value) {
            if ("level".equals(name)) {
                level = StakeLevel.valueOf(value);
            }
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
                public void visit(String name, Object value) {
                    values.add((String) value);
                }

                @Override
                public void visitEnd() {
                    mutators = Set.copyOf(values);
                }
            };
        }

        @Override
        public void visitEnd() {
            if (mutatorsSeen && mutators.isEmpty()) {
                // Ruled 2026-12-11: an explicitly empty mutators array means NONE — the annotation
                // applies to no operator. Treated as absent (omitted stays the blanket form), and
                // the likely user error is warned about.
                LOG.warning(location + " @Stake: mutators array is empty — no mutators set, so the "
                        + "annotation applies to no operator and is treated as absent; omit mutators "
                        + "to apply to all operators");
                return;
            }
            onComplete.accept(Stake.of(level, mutators, text));
        }
    }
}

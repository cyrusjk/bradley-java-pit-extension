/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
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

    private StakeResolver() {}

    /**
     * The effective stake for a test method: the method's {@code @Stake} if present, else the
     * declaring class's, else {@link Stake#normal()}. Method-level overrides class-level.
     */
    public static Stake read(byte[] testClassBytes, String methodName) {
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
                                        ? new CollectingVisitor(stake -> classStake[0] = stake)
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
                                        return STAKE_DESCRIPTOR.equals(desc)
                                                ? new CollectingVisitor(
                                                        stake -> methodStake[0] = stake)
                                                : null;
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (matches[0] > 1) {
            throw new IllegalArgumentException(
                    "ambiguous test method name '" + methodName + "': " + matches[0]
                            + " methods match");
        }
        if (null != methodStake[0]) {
            return methodStake[0];
        }
        return null != classStake[0] ? classStake[0] : Stake.normal();
    }

    /**
     * A finding's stake from the stakes of the tests that own the mutant: the maximum-level stake
     * among those that apply to {@code operator}. A stake applies when its {@code mutators} is empty
     * or contains the operator. No applicable stake resolves to {@link Stake#normal()}.
     */
    public static Stake resolve(Collection<Stake> owningStakes, String operator) {
        Stake max = null;
        for (Stake stake : owningStakes) {
            if (stake.mutators().isEmpty() || stake.mutators().contains(operator)) {
                if (null == max || stake.level().compareTo(max.level()) > 0) {
                    max = stake;
                }
            }
        }
        return null == max ? Stake.normal() : max;
    }

    /** Whether any finding's level fails the build — a {@link StakeLevel#CRITICAL} finding. */
    public static boolean failsBuild(Collection<StakeLevel> findingLevels) {
        return findingLevels.contains(StakeLevel.CRITICAL);
    }

    /** Whether a level is counted in the main stats — everything but {@link StakeLevel#IGNORABLE}. */
    public static boolean countedInStats(StakeLevel level) {
        return level != StakeLevel.IGNORABLE;
    }

    /**
     * The effective stake for a killing/covering test, read from its identifier (PIT's test
     * description: {@code className.[engine:…]/[class:…]/[method:…()]}). A test whose class bytes are
     * absent contributes {@link Stake#normal()}.
     */
    public static Stake ofTest(String testIdentifier, Function<String, byte[]> classBytes) {
        byte[] bytes = classBytes.apply(classNameOf(testIdentifier));
        return null == bytes ? Stake.normal() : read(bytes, methodNameOf(testIdentifier));
    }

    private static String classNameOf(String identifier) {
        int engine = identifier.indexOf(".[engine:");
        return engine < 0 ? identifier : identifier.substring(0, engine);
    }

    private static String methodNameOf(String identifier) {
        String prefix = "[method:";
        int start = identifier.indexOf(prefix);
        if (start < 0) {
            return "";
        }
        start += prefix.length();
        int end = identifier.indexOf(']', start);
        String method = end < 0 ? identifier.substring(start) : identifier.substring(start, end);
        return method.endsWith("()") ? method.substring(0, method.length() - 2) : method;
    }

    /** Collects the members of one {@code @Stake} annotation into a {@link Stake} on {@code visitEnd}. */
    private static final class CollectingVisitor extends AnnotationVisitor {

        private final Consumer<Stake> onComplete;
        private StakeLevel level = StakeLevel.NORMAL;
        private Set<String> mutators = Set.of();
        private String text = "";

        CollectingVisitor(Consumer<Stake> onComplete) {
            super(Opcodes.ASM9);
            this.onComplete = onComplete;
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
            onComplete.accept(Stake.of(level, mutators, text));
        }
    }
}

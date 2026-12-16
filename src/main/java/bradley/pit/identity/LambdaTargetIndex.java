/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Resolves the lambda or method-reference target of a stream stage from the class constant pool
 * (contract C5 Amendment 1). The stream operators' mutation description names the stage but not
 * the predicate it consumes; the {@code invokedynamic} that builds the predicate carries the
 * implementation method handle, and that handle is the source-level target the stage's delta is
 * keyed on. The index is built once from the class bytes and is a pure function of them.
 *
 * <p>A method reference target is its owner and method name; a synthetic lambda body is canonicalised
 * to the owner and the first source line of the lambda implementation method, so no pool index,
 * bytecode offset or compiler-generated ordinal enters the signature. An unreadable or malformed
 * class contributes nothing; the index never throws.
 */
public final class LambdaTargetIndex {

    private static final String STREAM = "java/util/stream/Stream";
    private static final Map<String, Set<String>> STAGE_DESCRIPTORS = Map.of(
            "filter", Set.of("(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"),
            "sorted", Set.of("()Ljava/util/stream/Stream;",
                    "(Ljava/util/Comparator;)Ljava/util/stream/Stream;"),
            "distinct", Set.of("()Ljava/util/stream/Stream;"),
            "limit", Set.of("(J)Ljava/util/stream/Stream;"),
            "skip", Set.of("(J)Ljava/util/stream/Stream;"));

    private final Map<String, String> siteTargets;
    private final Map<String, StreamSite> lambdaSites;
    private final Map<String, Integer> lambdaLines;
    private final Set<String> syntheticLambdas;

    private LambdaTargetIndex(
            Map<String, String> siteTargets,
            Map<String, StreamSite> lambdaSites,
            Map<String, Integer> lambdaLines,
            Set<String> syntheticLambdas) {
        this.siteTargets = siteTargets;
        this.lambdaSites = lambdaSites;
        this.lambdaLines = lambdaLines;
        this.syntheticLambdas = syntheticLambdas;
    }

    /** An index over no classes: every lookup returns null and stream targets fall back to "stream". */
    public static LambdaTargetIndex empty() {
        return new LambdaTargetIndex(Map.of(), Map.of(), Map.of(), Set.of());
    }

    /** Builds the index from the project class bytes; names whose bytes are absent are skipped. */
    public static LambdaTargetIndex scan(
            Function<String, byte[]> classBytes, Collection<String> classNames) {
        Map<String, byte[]> bytesByName = new LinkedHashMap<>();
        for (String name : classNames) {
            byte[] bytes = safeBytes(classBytes, name);
            if (bytes.length > 0) {
                bytesByName.put(name, bytes);
            }
        }
        Map<String, Integer> lambdaLines = new HashMap<>();
        Set<String> synthetic = new HashSet<>();
        for (byte[] bytes : bytesByName.values()) {
            collectLambdas(bytes, lambdaLines, synthetic);
        }
        Map<String, String> sites = new HashMap<>();
        Map<String, StreamSite> reverse = new HashMap<>();
        for (byte[] bytes : bytesByName.values()) {
            collectSites(bytes, lambdaLines, synthetic, sites, reverse);
        }
        return new LambdaTargetIndex(sites, reverse, lambdaLines, synthetic);
    }

    /** Reads one class's bytes; an unreadable source is absent, never a failure (empty bytes). */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the contract's failure behaviour is the catch
    private static byte[] safeBytes(
            Function<String, byte[]> classBytes, String name) {
        try {
            byte[] bytes = classBytes.apply(name);
            return null == bytes ? new byte[0] : bytes;
        } catch (RuntimeException unreadable) {
            return new byte[0];
        }
    }

    /** The canonical lambda target of the Stream stage call at this mutant site, or null. */
    public @Nullable String lambdaTargetAt(
            String className, String methodName, String methodDesc, int line, String stage) {
        return siteTargets.get(
                className + "\u0000" + methodName + "\u0000" + methodDesc + "\u0000" + line
                        + "\u0000" + stage);
    }

    /** The stream stage call that consumes a canonical lambda target, or null. */
    public @Nullable StreamSite siteOf(String canonicalTarget) {
        return lambdaSites.get(canonicalTarget);
    }

    /** Canonicalises a dotted owner and method name (a method reference or synthetic lambda). */
    public String canonicalTarget(String dottedOwner, String methodName) {
        return canonical(dottedOwner, methodName, lambdaLines, syntheticLambdas);
    }

    private static String canonical(
            String dottedOwner, String methodName,
            Map<String, Integer> lambdaLines, Set<String> synthetic) {
        String key = dottedOwner + "\u0000" + methodName;
        if (synthetic.contains(key)) {
            Integer line = lambdaLines.get(key);
            if (null != line && line > 0) {
                return dottedOwner + ".lambda#L" + line;
            }
        }
        return dottedOwner + "." + methodName;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the contract's failure behaviour is the catch
    private static void collectLambdas(
            byte[] bytes, Map<String, Integer> lambdaLines, Set<String> synthetic) {
        try {
            ClassReader reader = new ClassReader(bytes);
            String className = reader.getClassName().replace('/', '.');
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public @Nullable MethodVisitor visitMethod(
                        int access, String name, String desc, String signature, String[] exceptions) {
                    if ((access & Opcodes.ACC_SYNTHETIC) == 0 || !name.startsWith("lambda$")) {
                        return null;
                    }
                    String key = className + "\u0000" + name;
                    synthetic.add(key);
                    int methodAccess = access;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitLineNumber(int line, Label start) {
                            if ((methodAccess & Opcodes.ACC_SYNTHETIC) != 0) {
                                lambdaLines.putIfAbsent(key, line);
                            }
                        }
                    };
                }
            }, 0);
        } catch (RuntimeException unreadable) {
            // a malformed class contributes nothing; the positional fallback stays total
            return;
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the contract's failure behaviour is the catch
    private static void collectSites(
            byte[] bytes,
            Map<String, Integer> lambdaLines,
            Set<String> synthetic,
            Map<String, String> sites,
            Map<String, StreamSite> reverse) {
        try {
            ClassReader reader = new ClassReader(bytes);
            String className = reader.getClassName().replace('/', '.');
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(
                        int access, String methodName, String methodDesc, String signature,
                        String[] exceptions) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        private int line;
                        private boolean lastWasLambda;
                        private @Nullable String lastLambdaOwner;
                        private @Nullable String lastLambdaName;

                        private void clear() {
                            lastWasLambda = false;
                        }

                        @Override
                        public void visitLineNumber(int l, Label start) {
                            line = l;
                        }

                        @Override
                        public void visitInsn(int opcode) {
                            clear();
                        }

                        @Override
                        public void visitIntInsn(int opcode, int operand) {
                            clear();
                        }

                        @Override
                        public void visitVarInsn(int opcode, int varIndex) {
                            clear();
                        }

                        @Override
                        public void visitTypeInsn(int opcode, String type) {
                            clear();
                        }

                        @Override
                        public void visitFieldInsn(
                                int opcode, String owner, String name, String desc) {
                            clear();
                        }

                        @Override
                        public void visitLdcInsn(Object value) {
                            clear();
                        }

                        @Override
                        public void visitIincInsn(int varIndex, int increment) {
                            clear();
                        }

                        @Override
                        public void visitJumpInsn(int opcode, Label label) {
                            clear();
                        }

                        @Override
                        public void visitTableSwitchInsn(
                                int min, int max, Label dflt, Label... labels) {
                            clear();
                        }

                        @Override
                        public void visitLookupSwitchInsn(
                                Label dflt, int[] keys, Label[] labels) {
                            clear();
                        }

                        @Override
                        public void visitMultiANewArrayInsn(String desc, int numDimensions) {
                            clear();
                        }

                        @Override
                        public void visitInvokeDynamicInsn(
                                String name, String desc, Handle bsm, Object... args) {
                            if (args.length > 1 && args[1] instanceof Handle) {
                                Handle handle = (Handle) args[1];
                                lastWasLambda = true;
                                lastLambdaOwner = handle.getOwner().replace('/', '.');
                                lastLambdaName = handle.getName();
                            } else {
                                clear();
                            }
                        }

                        @Override
                        public void visitMethodInsn(
                                int opcode, String owner, String name, String desc, boolean itf) {
                            if (STREAM.equals(owner)) {
                                Set<String> descriptors = STAGE_DESCRIPTORS.get(name);
                                if (null != descriptors && descriptors.contains(desc)) {
                                    String target = "stream";
                                    if (lastWasLambda && null != lastLambdaOwner
                                            && null != lastLambdaName
                                            && ("filter".equals(name) || "sorted".equals(name))) {
                                        target = canonical(
                                                lastLambdaOwner, lastLambdaName, lambdaLines,
                                                synthetic);
                                    }
                                    String key = className + "\u0000" + methodName + "\u0000"
                                            + methodDesc + "\u0000" + line + "\u0000" + name;
                                    sites.putIfAbsent(key, target);
                                    if (!"stream".equals(target) && line > 0) {
                                        StreamSite candidate = new StreamSite(
                                                line, name,
                                                className + "\u0000" + methodName + "\u0000" + line
                                                        + "\u0000" + name);
                                        StreamSite prior = reverse.get(target);
                                        if (null == prior || candidate.order()
                                                .compareTo(prior.order()) < 0) {
                                            reverse.put(target, candidate);
                                        }
                                    }
                                }
                            }
                            clear();
                        }
                    };
                }
            }, 0);
        } catch (RuntimeException unreadable) {
            // a malformed class contributes nothing; the positional fallback stays total
            return;
        }
    }

    /** One stream stage call site consuming a lambda target. */
    public static final class StreamSite {

        private final int line;
        private final String stage;
        private final String order;

        StreamSite(int line, String stage, String order) {
            this.line = line;
            this.stage = stage;
            this.order = order;
        }

        public int getLine() {
            return line;
        }

        public String getStage() {
            return stage;
        }

        String order() {
            return order;
        }
    }
}

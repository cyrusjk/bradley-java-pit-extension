/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.pitest.reloc.asm.AnnotationVisitor;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Validates annotation mutator names against the run's operator universe (contract P7.2). Two
 * passes: {@link #sweepNames} runs at startup, before any mutation work, and reports every
 * improper name in one error; {@link #checkAtResultTime} is the result-time backup for tests
 * executing from classes the sweep did not cover. Improper names throw
 * {@link IllegalArgumentException} — the repo's convention for invalid input — naming the element,
 * the name, and the valid set. Both {@code @Survivable} and {@code @Stake} names are validated;
 * matching is the shipped bare-name rule.
 */
public final class MutatorNameValidator {

    private static final String SURVIVABLE_DESCRIPTOR = "Lbradley/annotations/Survivable;";
    private static final String STAKE_DESCRIPTOR = "Lbradley/annotations/Stake;";

    private MutatorNameValidator() {}

    /**
     * The startup sweep: every mutator name carried by {@code @Survivable}/{@code @Stake} in
     * {@code testClasses} must match {@code validOperators}. Throws one
     * {@link IllegalArgumentException} naming every improper location when any name matches
     * nothing.
     */
    public static void sweepNames(
            Map<String, byte[]> testClasses, Set<String> validOperators) {
        List<String> problems = new ArrayList<>();
        for (String className : new TreeSet<>(testClasses.keySet())) {
            byte[] bytes = testClasses.get(className);
            if (null != bytes) {
                scanClass(className, bytes, null, validOperators, problems);
            }
        }
        throwIfImproper(problems, validOperators);
    }

    /**
     * The result-time backup: the mutator names at {@code methodName} (and the class-level ones)
     * must match {@code validOperators}; throws naming class, method, name and valid set when any
     * matches nothing. Valid names pass silently — the backup never fires on membership.
     */
    public static void checkAtResultTime(
            String className,
            String methodName,
            byte[] testClassBytes,
            Set<String> validOperators) {
        List<String> problems = new ArrayList<>();
        if (null != testClassBytes) {
            scanClass(className, testClassBytes, methodName, validOperators, problems);
        }
        throwIfImproper(problems, validOperators);
    }

    private static void throwIfImproper(List<String> problems, Set<String> validOperators) {
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(
                    "improper mutator names in test annotations: " + String.join("; ", problems)
                            + "; valid operators: " + validOperators);
        }
    }

    /** Scans one class's annotations; a {@code null} {@code methodName} scans every method. */
    private static void scanClass(
            String className,
            byte[] bytes,
            String methodName,
            Set<String> universe,
            List<String> problems) {
        new ClassReader(bytes)
                .accept(
                        new ClassVisitor(Opcodes.ASM9) {
                            @Override
                            public AnnotationVisitor visitAnnotation(
                                    String descriptor, boolean visible) {
                                return isMutatorsAnnotation(descriptor)
                                        ? nameVisitor(className, universe, problems)
                                        : null;
                            }

                            @Override
                            public MethodVisitor visitMethod(
                                    int access,
                                    String name,
                                    String descriptor,
                                    String signature,
                                    String[] exceptions) {
                                if (null != methodName && !methodName.equals(name)) {
                                    return null;
                                }
                                return new MethodVisitor(Opcodes.ASM9) {
                                    @Override
                                    public AnnotationVisitor visitAnnotation(
                                            String desc, boolean visible) {
                                        return isMutatorsAnnotation(desc)
                                                ? nameVisitor(className + "#" + name, universe,
                                                        problems)
                                                : null;
                                    }
                                };
                            }
                        },
                        ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private static boolean isMutatorsAnnotation(String descriptor) {
        return SURVIVABLE_DESCRIPTOR.equals(descriptor) || STAKE_DESCRIPTOR.equals(descriptor);
    }

    /** Collects a {@code mutators} array's names, reporting each one the universe does not match. */
    private static AnnotationVisitor nameVisitor(
            String element, Set<String> universe, List<String> problems) {
        return new AnnotationVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitArray(String name) {
                if (!"mutators".equals(name)) {
                    return null;
                }
                return new AnnotationVisitor(Opcodes.ASM9) {
                    @Override
                    public void visit(String valueName, Object value) {
                        String mutator = (String) value;
                        if (!matches(mutator, universe)) {
                            problems.add(element + ": " + mutator);
                        }
                    }
                };
            }
        };
    }

    /** The shipped bare-name rule: the name, its bare name, or any universe id's bare name. */
    private static boolean matches(String name, Set<String> universe) {
        if (universe.contains(name)) {
            return true;
        }
        String bare = simpleNameOf(name);
        return universe.contains(bare)
                || universe.stream().anyMatch(id -> bare.equals(simpleNameOf(id)));
    }

    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }
}

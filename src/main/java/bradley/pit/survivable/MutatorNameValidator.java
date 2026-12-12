/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.stake.StakeDeclaration;
import bradley.pit.stake.StakeReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Validates annotation mutator names against the run's operator universe (contract P7.2). Two
 * passes: {@link #sweepNames} runs at startup, before any mutation work, and reports every
 * improper name in one error; {@link #checkAtResultTime} is the result-time backup for tests
 * executing from classes the sweep did not cover. Improper names throw
 * {@link IllegalArgumentException} — the repo's convention for invalid input — naming the element,
 * the name, and the valid set. Both {@code @Survivable} and {@code @Stake} names are validated;
 * matching is the shipped bare-name rule. The bytecode scan is the shared {@link AnnotationScanner}.
 */
public final class MutatorNameValidator {

    private static final AnnotationScanner SCANNER =
            AnnotationScanner.of(new StakeReader(), new SurvivableReader());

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
        ScannedClass scanned = SCANNER.scan(bytes);
        validate(className,
                scanned.classLevel(StakeDeclaration.class),
                scanned.classLevel(SurvivableDeclaration.class),
                universe, problems);
        for (MethodDeclaration method : scanned.getMethods()) {
            if (null != methodName && !methodName.equals(method.getName())) {
                continue;
            }
            validate(className + "#" + method.getName(),
                    method.declaration(StakeDeclaration.class),
                    method.declaration(SurvivableDeclaration.class),
                    universe, problems);
        }
    }

    private static void validate(
            String element,
            StakeDeclaration stake,
            SurvivableDeclaration survivable,
            Set<String> universe,
            List<String> problems) {
        if (null != stake) {
            validateNames(element, stake.getMutators(), universe, problems);
        }
        if (null != survivable) {
            validateNames(element, survivable.getMutators(), universe, problems);
        }
    }

    /** Reports each name the universe does not match, naming the element. */
    private static void validateNames(
            String element, Set<String> names, Set<String> universe, List<String> problems) {
        for (String name : names) {
            if (!matches(name, universe)) {
                problems.add(element + ": " + name);
            }
        }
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

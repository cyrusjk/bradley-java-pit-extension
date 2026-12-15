/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.domain.DomainResolver;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;

/**
 * Reads {@code @Survivable} from test bytecode and decides whether a mutant result leaves the
 * run's totals (contract P7.2). Exclusion is a verdict-free pure function of operator scope:
 * omitted {@code mutators} is the blanket form (every operator leaves), an explicitly empty array
 * is inert (discarded as absent, warned about), and a listed array covers only its names (bare-name
 * matching, as {@code @Stake}). Method-level overrides class-level. The bytecode scan is the shared
 * {@link AnnotationScanner}; this class is the {@code @Survivable} interpretation library the
 * {@link SurvivableHandler} delegates to. The resolved declaration is attributed to its declaring
 * test element and that element's {@code @Domain} labels (contract P8.1).
 */
@Slf4j
public final class SurvivableResolver {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new SurvivableReader());

    private SurvivableResolver() {}

    /**
     * The effective {@code @Survivable} declaration for a test method — method-over-class plus the
     * empty/omitted convention — or {@code null} when the element carries none. Disambiguates
     * overloads by {@code paramDescriptor} (a JVM parameter descriptor); a {@code null} descriptor
     * matches by name alone.
     */
    static SurvivableDeclaration declaration(
            ScannedClass scanned, String methodName, String paramDescriptor) {
        Resolved resolved = resolve(scanned, methodName, paramDescriptor);
        return null == resolved ? null : resolved.declaration;
    }

    /**
     * The effective declaration attributed to its declaring test element ({@code ClassName} for a
     * class-level declaration, {@code ClassName#method} for a method-level one) and the
     * {@code @Domain} labels that element carries (contract P8.1).
     *
     * @param packageDomains the declaring test class's package-level domains, or empty
     */
    static SurvivableDeclaration declaration(
            ScannedClass scanned,
            String className,
            String methodName,
            String paramDescriptor,
            Set<String> packageDomains) {
        Resolved resolved = resolve(scanned, methodName, paramDescriptor);
        if (null == resolved) {
            log.debug("Resolved @Survivable for {}#{}: none", className, methodName);
            return null;
        }
        String element = resolved.methodLevel ? className + "#" + methodName : className;
        log.debug("Resolved @Survivable for {}: {}", element, mutatorsText(resolved.declaration));
        if (resolved.methodLevel) {
            return resolved.declaration.attributedTo(
                    element,
                    DomainResolver.declaration(scanned, methodName, paramDescriptor, packageDomains));
        }
        return resolved.declaration.attributedTo(
                element, DomainResolver.classElementDomains(scanned, packageDomains));
    }

    /** The declaration's mutator scope for the log: the listed names, or {@code all} (blanket). */
    private static String mutatorsText(SurvivableDeclaration declaration) {
        return declaration.getMutatorsSeen() ? declaration.getMutators().toString() : "all";
    }

    /**
     * Whether a mutant result for {@code operator} at {@code methodName} leaves the run's totals.
     * The standalone read seam (mirroring {@code StakeResolver.read}): scan, resolve the effective
     * declaration, and check its scope.
     */
    public static boolean excludedFromTotals(
            byte[] testClassBytes, String methodName, String operator) {
        SurvivableDeclaration declaration =
                declaration(SCANNER.scan(testClassBytes), methodName, null);
        return null != declaration && covers(declaration, operator);
    }

    /**
     * Whether {@code declaration}'s scope covers {@code operator}: the omitted (blanket) form, an
     * explicitly listed name, or a bare-name match (as {@code @Stake}).
     */
    static boolean covers(SurvivableDeclaration declaration, String operator) {
        return !declaration.getMutatorsSeen()
                || declaration.getMutators().contains(operator)
                || declaration.getMutators().contains(simpleNameOf(operator));
    }

    /** Method-over-class resolution, recording which level supplied the effective declaration. */
    private static Resolved resolve(
            ScannedClass scanned, String methodName, String paramDescriptor) {
        SurvivableDeclaration classScope =
                effective(scanned.classLevel(SurvivableDeclaration.class), "class-level");
        SurvivableDeclaration methodScope = null;
        int matches = 0;
        for (MethodDeclaration method : scanned.getMethods()) {
            if (!methodName.equals(method.getName())) {
                continue;
            }
            if (null != paramDescriptor && !method.getDescriptor().startsWith(paramDescriptor)) {
                continue;
            }
            matches++;
            methodScope = effective(
                    method.declaration(SurvivableDeclaration.class), "method " + method.getName());
        }
        if (matches == 1 && null != methodScope) {
            return new Resolved(methodScope, true);
        }
        return null == classScope ? null : new Resolved(classScope, false);
    }

    /** Applies the ruled convention: explicit-empty is absent (warned); omitted is blanket. */
    private static SurvivableDeclaration effective(
            SurvivableDeclaration declaration, String location) {
        if (null == declaration) {
            return null;
        }
        if (declaration.getExplicitlyEmpty()) {
            // Ruled 2026-12-11 (P7.2): an explicitly empty mutators array means NONE — treated
            // as absent (omitted stays the blanket form), and the likely user error is warned.
            log.warn("{} @Survivable: mutators array is empty — no mutators set, so "
                    + "the annotation applies to no operator and is treated as absent; omit "
                    + "mutators to apply to all operators", location);
            return null;
        }
        return declaration;
    }

    /** The operator's bare name — everything after the last {@code '.'} (e.g. {@code SWAP_PARAMS}). */
    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }

    /** An effective declaration and whether it came from the method level or the class level. */
    private static final class Resolved {

        private final SurvivableDeclaration declaration;
        private final boolean methodLevel;

        private Resolved(SurvivableDeclaration declaration, boolean methodLevel) {
            this.declaration = declaration;
            this.methodLevel = methodLevel;
        }
    }
}

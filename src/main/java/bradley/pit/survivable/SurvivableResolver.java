/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import java.util.logging.Logger;

/**
 * Reads {@code @Survivable} from test bytecode and decides whether a mutant result leaves the
 * run's totals (contract P7.2). Exclusion is a verdict-free pure function of operator scope:
 * omitted {@code mutators} is the blanket form (every operator leaves), an explicitly empty array
 * is inert (discarded as absent, warned about), and a listed array covers only its names (bare-name
 * matching, as {@code @Stake}). Method-level overrides class-level. The bytecode scan is the shared
 * {@link AnnotationScanner}; this class is the {@code @Survivable} interpretation library the
 * {@link SurvivableHandler} delegates to.
 */
public final class SurvivableResolver {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new SurvivableReader());

    private static final Logger LOG = Logger.getLogger("bradley.pit.survivable");

    private SurvivableResolver() {}

    /**
     * The effective {@code @Survivable} declaration for a test method — method-over-class plus the
     * empty/omitted convention — or {@code null} when the element carries none. Disambiguates
     * overloads by {@code paramDescriptor} (a JVM parameter descriptor); a {@code null} descriptor
     * matches by name alone.
     */
    static SurvivableDeclaration declaration(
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
        return matches == 1 && null != methodScope ? methodScope : classScope;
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

    /** Applies the ruled convention: explicit-empty is absent (warned); omitted is blanket. */
    private static SurvivableDeclaration effective(
            SurvivableDeclaration declaration, String location) {
        if (null == declaration) {
            return null;
        }
        if (declaration.getExplicitlyEmpty()) {
            // Ruled 2026-12-11 (P7.2): an explicitly empty mutators array means NONE — treated
            // as absent (omitted stays the blanket form), and the likely user error is warned.
            LOG.warning(location + " @Survivable: mutators array is empty — no mutators set, so "
                    + "the annotation applies to no operator and is treated as absent; omit "
                    + "mutators to apply to all operators");
            return null;
        }
        return declaration;
    }

    /** The operator's bare name — everything after the last {@code '.'} (e.g. {@code SWAP_PARAMS}). */
    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }
}
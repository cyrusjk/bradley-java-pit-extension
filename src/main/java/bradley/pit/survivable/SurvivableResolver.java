/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Reads {@code @Survivable} from test bytecode and decides whether a mutant result leaves the
 * run's totals (contract P7.2). Exclusion is a verdict-free pure function of operator scope:
 * omitted {@code mutators} is the blanket form (every operator leaves), an explicitly empty array
 * is inert (discarded as absent, warned about), and a listed array covers only its names
 * (bare-name matching, as {@code @Stake}). Method-level overrides class-level; with no annotation
 * at the element or its class, nothing is excluded. The bytecode scan is the shared
 * {@link AnnotationScanner}.
 */
public final class SurvivableResolver {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new SurvivableReader());

    private static final Logger LOG = Logger.getLogger("bradley.pit.survivable");

    private SurvivableResolver() {}

    /**
     * Whether a mutant result for {@code operator} at {@code methodName} leaves the run's totals.
     * The method's {@code @Survivable} scope if present, else the declaring class's, else false.
     */
    public static boolean excludedFromTotals(
            byte[] testClassBytes, String methodName, String operator) {
        ScannedClass scanned = SCANNER.scan(testClassBytes);
        Scope classScope =
                effective(scanned.classLevel(SurvivableDeclaration.class), "class-level");
        Scope methodScope = null;
        int matches = 0;
        for (MethodDeclaration method : scanned.methods()) {
            if (!methodName.equals(method.name())) {
                continue;
            }
            matches++;
            methodScope = effective(
                    method.declaration(SurvivableDeclaration.class), "method " + method.name());
        }
        Scope scope = matches == 1 && null != methodScope ? methodScope : classScope;
        return null != scope && scope.covers(operator);
    }

    /** Applies the ruled convention: explicit-empty is absent (warned); omitted is blanket. */
    private static Scope effective(SurvivableDeclaration declaration, String location) {
        if (null == declaration) {
            return null;
        }
        if (declaration.explicitlyEmpty()) {
            // Ruled 2026-12-11 (P7.2): an explicitly empty mutators array means NONE — treated
            // as absent (omitted stays the blanket form), and the likely user error is warned.
            LOG.warning(location + " @Survivable: mutators array is empty — no mutators set, so "
                    + "the annotation applies to no operator and is treated as absent; omit "
                    + "mutators to apply to all operators");
            return null;
        }
        return new Scope(!declaration.mutatorsSeen(), declaration.mutators());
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
}

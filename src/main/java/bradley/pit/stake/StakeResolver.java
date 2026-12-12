/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.annotation.IdentifierParser;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Logger;

/**
 * Reads {@code @Stake} from test bytecode and resolves a finding's significance (contract P7.1).
 * Read is a report-time concern: the listener reaches test bytes via
 * {@code ReportOptions.getClassPath()}, so no custom {@code TestPlugin} is required. The bytecode
 * scan is the shared {@link AnnotationScanner}; this class applies the stake-specific
 * interpretation — method-over-class, the omitted/empty convention, and the warning — which
 * {@link StakeHandler} exposes to the annotation coordinator.
 */
public final class StakeResolver {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new StakeReader());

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
        StakeDeclaration declaration =
                declaration(SCANNER.scan(testClassBytes), methodName, paramDescriptor);
        return null == declaration ? Stake.normal() : toStake(declaration);
    }

    /**
     * The effective {@code @Stake} declaration for a test method — method-over-class plus the
     * empty/omitted convention — or {@code null} when the element carries none. Shared with
     * {@link StakeHandler#effective}; disambiguates overloads by {@code paramDescriptor}, falling
     * back to the class stake on an ambiguous name rather than aborting the report.
     */
    static StakeDeclaration declaration(
            ScannedClass scanned, String methodName, String paramDescriptor) {
        StakeDeclaration classStake =
                effective(scanned.classLevel(StakeDeclaration.class), "class-level");
        StakeDeclaration methodStake = null;
        int matches = 0;
        for (MethodDeclaration method : scanned.getMethods()) {
            if (!methodName.equals(method.getName())) {
                continue;
            }
            if (null != paramDescriptor && !method.getDescriptor().startsWith(paramDescriptor)) {
                continue;
            }
            matches++;
            methodStake = effective(
                    method.declaration(StakeDeclaration.class), "method " + method.getName());
        }
        return matches == 1 && null != methodStake ? methodStake : classStake;
    }

    /**
     * Applies the ruled convention: an explicitly empty array is absent (warned about); an omitted
     * member stays the blanket form ({@link Stake}'s empty set); a missing annotation stays
     * {@code null}.
     */
    private static StakeDeclaration effective(StakeDeclaration declaration, String location) {
        if (null != declaration && declaration.getExplicitlyEmpty()) {
            // Ruled 2026-12-11: an explicitly empty mutators array means NONE — the annotation
            // applies to no operator. Treated as absent (omitted stays the blanket form), and
            // the likely user error is warned about.
            LOG.warning(location + " @Stake: mutators array is empty — no mutators set, so the "
                    + "annotation applies to no operator and is treated as absent; omit mutators "
                    + "to apply to all operators");
            return null;
        }
        return declaration;
    }

    /** The declaration-as-stake conversion, shared with {@link StakeHandler#decide}. */
    static Stake toStake(StakeDeclaration declaration) {
        return Stake.of(declaration.getLevel(), declaration.getMutators(), declaration.getText());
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
        ordered.sort(Comparator.comparing(Stake::getLevel).thenComparing(Stake::getText));
        for (Stake stake : ordered) {
            if (stake.getMutators().isEmpty()
                    || stake.getMutators().contains(operator)
                    || stake.getMutators().contains(simpleNameOf(operator))) {
                if (null == max || stake.getLevel().compareTo(max.getLevel()) > 0) {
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
        byte[] bytes = classBytes.apply(IdentifierParser.classNameOf(testIdentifier));
        return null == bytes ? Stake.normal()
                : read(bytes,
                        IdentifierParser.methodNameOf(testIdentifier),
                        IdentifierParser.paramDescriptorOf(testIdentifier));
    }
}

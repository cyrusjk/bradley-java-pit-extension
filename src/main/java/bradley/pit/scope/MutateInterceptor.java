/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import bradley.annotations.MutateScope;
import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.IdentifierParser;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.CoverageDatabase;
import org.pitest.coverage.TestInfo;
import org.pitest.mutationtest.EngineArguments;
import org.pitest.mutationtest.build.InterceptorParameters;
import org.pitest.mutationtest.build.InterceptorType;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.build.TestPrioritiser;
import org.pitest.mutationtest.config.ReportOptions;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationEngine;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.GregorEngineFactory;
import org.pitest.mutationtest.engine.gregor.config.Mutator;
import org.pitest.bytecode.analysis.ClassTree;

/**
 * The engine-time {@code @Mutate} seam (contract P7.4, experimental): a PIT
 * {@link MutationInterceptor} of type {@code FILTER} that resolves each mutant's operator against
 * its covering tests' annotations, dropping mutants the policy excludes and adding mutants for
 * operators a covering test widens beyond the configured set. Runs post-coverage (FILTER is not in
 * PIT's pre-scan), so the tests covering a mutant are known when the policy is applied.
 */
@Slf4j
public final class MutateInterceptor implements MutationInterceptor {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new MutateReader());

    private final InterceptorParameters params;
    private final Set<String> defaultGuids;
    private final Map<String, Set<String>> guidsByName = new HashMap<>();
    private final Map<String, Optional<ScannedClass>> scannedByClass = new HashMap<>();
    private final Map<String, Optional<MutateDeclaration>> declarationByTest = new HashMap<>();
    private final Map<String, Mutater> widenedMutaters = new HashMap<>();

    public MutateInterceptor(InterceptorParameters params) {
        this.params = params;
        this.defaultGuids = configuredGuids(params.data());
    }

    @Override
    public InterceptorType type() {
        return InterceptorType.FILTER;
    }

    @Override
    public void begin(ClassTree clazz) {
        // Per-class state is keyed from the mutations themselves; nothing to reset.
    }

    @Override
    public void end() {
        // No per-class state.
    }

    @Override
    public Collection<MutationDetails> intercept(
            Collection<MutationDetails> mutations, Mutater m) {
        if (mutations.isEmpty()) {
            return mutations;
        }
        Map<ClassName, List<MutationDetails>> byClass = new LinkedHashMap<>();
        for (MutationDetails mutation : mutations) {
            byClass.computeIfAbsent(mutation.getClassName(), k -> new ArrayList<>()).add(mutation);
        }
        List<MutationDetails> kept = new ArrayList<>();
        for (Map.Entry<ClassName, List<MutationDetails>> entry : byClass.entrySet()) {
            keepClass(entry.getKey(), entry.getValue(), kept);
        }
        return kept;
    }

    private void keepClass(
            ClassName clazz, List<MutationDetails> existing, List<MutationDetails> kept) {
        Map<MutationIdentifier, MutationDetails> candidates = new LinkedHashMap<>();
        for (MutationDetails mutation : existing) {
            candidates.put(mutation.getId(), mutation);
        }
        Set<String> widenNames = widenNamesCovering(clazz);
        if (!widenNames.isEmpty()) {
            Mutater widened = widenedMutater(widenNames);
            for (MutationDetails extra : widened.findMutations(clazz)) {
                candidates.putIfAbsent(extra.getId(), extra);
            }
        }
        for (MutationDetails mutation : candidates.values()) {
            if (allowed(mutation)) {
                kept.add(mutation);
            }
        }
    }

    /**
     * The broaden names any test covering {@code clazz} names, filtered to names that bring at
     * least one operator outside the configured default set — the only ones needing generation.
     */
    private Set<String> widenNamesCovering(ClassName clazz) {
        Set<String> names = new LinkedHashSet<>();
        for (TestInfo test : params.coverage().getTestsForClass(clazz)) {
            MutateDeclaration declaration = declaration(test.getName());
            if (null != declaration
                    && !declaration.isInert()
                    && declaration.getScope() == MutateScope.WIDEN) {
                names.addAll(declaration.getOperators());
            }
        }
        Set<String> beyondDefault = new LinkedHashSet<>();
        for (String name : names) {
            Set<String> guids = guidsOf(name);
            if (guids.stream().anyMatch(guid -> !defaultGuids.contains(guid))) {
                beyondDefault.add(name);
            }
        }
        return beyondDefault;
    }

    private boolean allowed(MutationDetails mutation) {
        List<MutateDeclaration> declarations = new ArrayList<>();
        for (TestInfo test : params.testPrioritiser().assignTests(mutation)) {
            MutateDeclaration declaration = declaration(test.getName());
            if (null != declaration) {
                declarations.add(declaration);
            }
        }
        if (declarations.isEmpty()) {
            // No covering test carries @Mutate: the configured default set applies. A generated
            // widening candidate is not in that set, so it is dropped (P7.4 O3/O11).
            return defaultGuids.contains(mutation.getMutator());
        }
        return MutatePolicy.of(declarations, this::guidsOf)
                .allows(mutation.getMutator(), defaultGuids);
    }

    private Mutater widenedMutater(Set<String> names) {
        String key = String.join(",", new TreeSet<>(names));
        return widenedMutaters.computeIfAbsent(
                key,
                k -> {
                    MutationEngine engine = new GregorEngineFactory()
                            .createEngine(new EngineArguments(
                                    new ArrayList<>(names), params.data().getExcludedMethods()));
                    return engine.createMutator(params.source());
                });
    }

    /** The effective declaration for a test identifier, with the inert/unknown warnings. */
    private MutateDeclaration declaration(String testIdentifier) {
        Optional<MutateDeclaration> cached = declarationByTest.computeIfAbsent(
                testIdentifier, this::resolveDeclaration);
        return cached.orElse(null);
    }

    private Optional<MutateDeclaration> resolveDeclaration(String testIdentifier) {
        String className = IdentifierParser.classNameOf(testIdentifier);
        ScannedClass scanned = scan(className);
        if (null == scanned) {
            return Optional.empty();
        }
        MutateDeclaration method = methodDeclaration(
                scanned,
                IdentifierParser.methodNameOf(testIdentifier),
                IdentifierParser.paramDescriptorOf(testIdentifier));
        if (null != method && method.getExplicitlyEmpty()) {
            // Explicitly empty = NOTHING: inert, falls through to the class-level declaration.
            log.warn("@Mutate on {}: operators array is empty — annotation is inert",
                    testIdentifier);
            return classDeclaration(scanned, className);
        }
        if (null != method) {
            return warnUnknown(testIdentifier, method);
        }
        return classDeclaration(scanned, className);
    }

    private Optional<MutateDeclaration> classDeclaration(ScannedClass scanned, String className) {
        MutateDeclaration declaration = scanned.classLevel(MutateDeclaration.class);
        if (null == declaration) {
            return Optional.empty();
        }
        if (declaration.getExplicitlyEmpty()) {
            log.warn("@Mutate on {} (class-level): operators array is empty — annotation is inert",
                    className);
            return Optional.empty();
        }
        return warnUnknown(className, declaration);
    }

    private Optional<MutateDeclaration> warnUnknown(
            String element, MutateDeclaration declaration) {
        for (String name : declaration.getOperators()) {
            if (guidsOf(name).isEmpty()) {
                log.warn("@Mutate on {}: unknown operator '{}' — ignored", element, name);
            }
        }
        return Optional.of(declaration);
    }

    /**
     * The method-level declaration, disambiguating overloads by {@code paramDescriptor}; a method
     * without one falls through to the class-level declaration (method-over-class, P7.4 O6).
     */
    private static MutateDeclaration methodDeclaration(
            ScannedClass scanned, String methodName, String paramDescriptor) {
        MutateDeclaration declaration = null;
        int matches = 0;
        for (MethodDeclaration method : scanned.getMethods()) {
            if (!methodName.equals(method.getName())) {
                continue;
            }
            if (null != paramDescriptor && !method.getDescriptor().startsWith(paramDescriptor)) {
                continue;
            }
            matches++;
            declaration = method.declaration(MutateDeclaration.class);
        }
        return matches == 1 ? declaration : null;
    }

    private ScannedClass scan(String className) {
        Optional<ScannedClass> cached = scannedByClass.computeIfAbsent(
                className,
                name -> Optional.ofNullable(params.source().getBytes(name).orElse(null))
                        .map(SCANNER::scan));
        return cached.orElse(null);
    }

    private Set<String> guidsOf(String operatorName) {
        return guidsByName.computeIfAbsent(operatorName, MutateInterceptor::resolveGuids);
    }

    /** Resolves an operator id (exact registry key, or bare-name fallback) to mutator guids. */
    static Set<String> resolveGuids(String operatorName) {
        Collection<MethodMutatorFactory> factories = Mutator.byName(operatorName);
        if (factories.isEmpty()) {
            factories = Mutator.allMutatorIds().stream()
                    .filter(id -> !id.equals(operatorName)
                            && simpleNameOf(id).equals(operatorName))
                    .flatMap(id -> Mutator.byName(id).stream())
                    .collect(Collectors.toList());
        }
        return factories.stream()
                .map(MethodMutatorFactory::getGloballyUniqueId)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String simpleNameOf(String operator) {
        int dot = operator.lastIndexOf('.');
        return dot < 0 ? operator : operator.substring(dot + 1);
    }

    /** The configured run's operator guids (PIT's defaults when {@code mutators=} is unset). */
    private static Set<String> configuredGuids(ReportOptions data) {
        Collection<String> configured = data.getMutators();
        Collection<MethodMutatorFactory> factories =
                null == configured || configured.isEmpty()
                        ? Mutator.newDefaults()
                        : Mutator.fromStrings(configured);
        return factories.stream()
                .map(MethodMutatorFactory::getGloballyUniqueId)
                .collect(Collectors.toUnmodifiableSet());
    }
}

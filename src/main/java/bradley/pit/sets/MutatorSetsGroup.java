/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.sets;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.AbstractList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/**
 * Registers the user-defined mutation sets of contract P8.4 into PIT's mutator registry, on the
 * same {@code MutatorGroup} mechanism the family aliases use — so {@code --mutators} resolves a
 * set name exactly as it resolves {@code DEFAULTS} or {@code bradley.ENVIRONMENT}: PIT's own
 * exclusions, {@code ALL}, dedup and unknown-name error all apply.
 *
 * <p>The file path comes from the {@code bradley.mutatorSets} system property — the only channel
 * readable when PIT resolves mutators (engine creation precedes listener creation, so neither the
 * {@code configPath} TOML file nor a feature parameter exists yet). Absent the property, nothing
 * is registered. Each set is registered as a list that resolves on first use — the point at which
 * every group service has registered — so a set may name another set, a PIT group or a family
 * alias regardless of ServiceLoader ordering; cycles and unknown members fail loudly.
 */
public final class MutatorSetsGroup implements MutatorGroup {

    /** The system property naming the sets file; absent, no sets are registered. */
    public static final String PROPERTY = "bradley.mutatorSets";

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        final String path = System.getProperty(PROPERTY);
        if (null == path) {
            return;
        }
        if (path.isBlank()) {
            throw new IllegalArgumentException(
                    "mutator sets: property " + PROPERTY + " is blank");
        }
        final Path file;
        try {
            file = Path.of(path);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("mutator sets: unusable path " + path, e);
        }
        final MutatorSetsConfig config = MutatorSetsConfig.load(file);
        for (final String name : config.setNames()) {
            if (mutators.containsKey(name)) {
                throw new IllegalArgumentException("mutator set '" + name
                        + "' collides with a registered mutator or group");
            }
        }
        final SetResolver resolver = new SetResolver(mutators, config);
        for (final String name : config.setNames()) {
            mutators.put(name, new LazyMutatorSet(resolver, name));
        }
    }

    /**
     * Expands a set's member names against the registry, caching the result. A member that is
     * itself a set resolves through the same path, so the in-progress stack detects cycles; a
     * member that names nothing fails naming the set and the member.
     */
    private static final class SetResolver {
        private final Map<String, List<MethodMutatorFactory>> registry;
        private final MutatorSetsConfig config;
        private final Deque<String> stack = new ArrayDeque<>();
        private final Map<String, List<MethodMutatorFactory>> cache = new HashMap<>();

        SetResolver(
                final Map<String, List<MethodMutatorFactory>> registry,
                final MutatorSetsConfig config) {
            this.registry = registry;
            this.config = config;
        }

        List<MethodMutatorFactory> resolve(final String name) {
            final List<MethodMutatorFactory> cached = cache.get(name);
            if (null != cached) {
                return cached;
            }
            if (stack.contains(name)) {
                throw new IllegalArgumentException("mutator set cycle: "
                        + String.join(" -> ", stack) + " -> " + name);
            }
            stack.push(name);
            try {
                final List<MethodMutatorFactory> expanded = new ArrayList<>();
                for (final String member : config.membersOf(name)) {
                    final List<MethodMutatorFactory> hit = registry.get(member);
                    if (null == hit) {
                        throw new IllegalArgumentException("mutator set '" + name
                                + "' references unknown mutator or set '" + member + "'");
                    }
                    if (hit instanceof LazyMutatorSet) {
                        expanded.addAll(resolve(member));
                    } else {
                        expanded.addAll(hit);
                    }
                }
                final List<MethodMutatorFactory> result = List.copyOf(expanded);
                cache.put(name, result);
                return result;
            } finally {
                stack.pop();
            }
        }
    }

    /**
     * A registered set whose members expand on first access, not at registration: group services
     * register in ServiceLoader order, so a member that names another group is only resolvable
     * once every service has registered — which first use guarantees.
     */
    private static final class LazyMutatorSet extends AbstractList<MethodMutatorFactory> {
        private final SetResolver resolver;
        private final String name;
        private List<MethodMutatorFactory> resolved;

        LazyMutatorSet(final SetResolver resolver, final String name) {
            this.resolver = resolver;
            this.name = name;
        }

        private List<MethodMutatorFactory> ensure() {
            if (null == resolved) {
                resolved = resolver.resolve(name);
            }
            return resolved;
        }

        @Override
        public MethodMutatorFactory get(final int index) {
            return ensure().get(index);
        }

        @Override
        public int size() {
            return ensure().size();
        }
    }
}
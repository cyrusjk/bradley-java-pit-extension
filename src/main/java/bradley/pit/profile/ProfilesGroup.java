/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.profile;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.config.MutatorGroup;

/**
 * Registers the profiles of contract P8.5 into PIT's mutator registry through the same
 * {@code MutatorGroup} mechanism P8.4 uses for sets, so {@code --mutators PROFILE} selects the
 * profile's mutations with PIT's own exclusions, {@code ALL}, dedup and unknown-name error. The
 * profiles file path comes from the {@code bradley.profiles} system property — readable at engine
 * creation, when PIT resolves mutators. Absent the property, nothing is registered; each profile
 * resolves on first use so members may name sets, groups, aliases or other profiles regardless of
 * ServiceLoader ordering.
 */
public final class ProfilesGroup implements MutatorGroup {

    /** The system property naming the profiles file; absent, no profiles are registered. */
    public static final String PROPERTY = "bradley.profiles";

    @Override
    public void register(final Map<String, List<MethodMutatorFactory>> mutators) {
        final String path = System.getProperty(PROPERTY);
        if (null == path) {
            return;
        }
        if (path.isBlank()) {
            throw new IllegalArgumentException("profiles: property " + PROPERTY + " is blank");
        }
        final Path file;
        try {
            file = Path.of(path);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("profiles: unusable path " + path, e);
        }
        final ProfilesConfig config = ProfilesConfig.load(file);
        for (final String name : config.profileNames()) {
            if (mutators.containsKey(name)) {
                throw new IllegalArgumentException("profile '" + name
                        + "' collides with a registered mutator or group");
            }
        }
        final Resolver resolver = new Resolver(mutators, config);
        for (final String name : config.profileNames()) {
            mutators.put(name, new LazyProfile(resolver, name));
        }
    }

    private static final class Resolver {
        private final Map<String, List<MethodMutatorFactory>> registry;
        private final ProfilesConfig config;
        private final Deque<String> stack = new ArrayDeque<>();
        private final Map<String, List<MethodMutatorFactory>> cache = new HashMap<>();

        Resolver(
                final Map<String, List<MethodMutatorFactory>> registry,
                final ProfilesConfig config) {
            this.registry = registry;
            this.config = config;
        }

        List<MethodMutatorFactory> resolve(final String name) {
            final List<MethodMutatorFactory> cached = cache.get(name);
            if (null != cached) {
                return cached;
            }
            if (stack.contains(name)) {
                throw new IllegalArgumentException("profile cycle: "
                        + String.join(" -> ", stack) + " -> " + name);
            }
            stack.push(name);
            try {
                final ProfilesConfig.Profile profile = config.profile(name);
                if (null == profile) {
                    throw new IllegalStateException("profile '" + name + "' vanished");
                }
                final List<MethodMutatorFactory> expanded = new ArrayList<>();
                for (final String member : profile.mutators()) {
                    final List<MethodMutatorFactory> hit = registry.get(member);
                    if (null == hit) {
                        throw new IllegalArgumentException("profile '" + name
                                + "' references unknown mutator, set or profile '" + member + "'");
                    }
                    if (hit instanceof LazyProfile) {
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

    private static final class LazyProfile extends AbstractList<MethodMutatorFactory> {
        private final Resolver resolver;
        private final String name;
        private List<MethodMutatorFactory> resolved;

        LazyProfile(final Resolver resolver, final String name) {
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

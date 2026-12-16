/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The per-result effect collection the annotation handlers emit for one mutant result. Handlers add
 * typed effects; consumers query them by type. The disposition carries the resolver's per-result
 * output (an interpretation) — the conclusions consumers draw from it (excluded? fails the build?)
 * are derived downstream, never stored.
 */
public final class Disposition {

    private final List<Object> effects = new ArrayList<>();

    /** Creates an empty disposition. */
    public Disposition() {}

    /**
     * Records one handler's per-result effect.
     *
     * @param effect the effect to record
     * @param <E> the effect type
     */
    public <E> void add(E effect) {
        effects.add(effect);
    }

    /**
     * Every effect of {@code type}, in the order the handlers emitted them.
     *
     * @param type the effect type to collect
     * @param <E> the effect type
     * @return the matching effects
     */
    public <E> List<E> of(Class<E> type) {
        return effects.stream().filter(type::isInstance).map(type::cast).collect(Collectors.toList());
    }
}

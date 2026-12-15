/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import org.pitest.mutationtest.build.InterceptorParameters;
import org.pitest.mutationtest.build.MutationInterceptor;
import org.pitest.mutationtest.build.MutationInterceptorFactory;
import org.pitest.plugin.Feature;

/**
 * The SPI factory that registers the experimental {@code @Mutate} engine-time seam (contract
 * P7.4), feature {@code bradley-scope}, on by default. Disable with {@code --features
 * -bradley-scope}.
 */
public final class MutateInterceptorFactory implements MutationInterceptorFactory {

    @Override
    public MutationInterceptor createInterceptor(InterceptorParameters params) {
        return new MutateInterceptor(params);
    }

    @Override
    public String description() {
        return "experimental @Mutate operator policy (narrow/widen operators per covered code)";
    }

    @Override
    public Feature provides() {
        return Feature.named("bradley-scope")
                .withOnByDefault(true)
                .withDescription(description());
    }
}

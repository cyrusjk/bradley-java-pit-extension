/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantKey;
import bradley.pit.run.ClassPathIndex;
import java.io.IOException;
import java.io.Reader;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.History;
import org.pitest.mutationtest.HistoryFactory;
import org.pitest.mutationtest.HistoryParams;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.incremental.WriterFactory;
import org.pitest.plugin.Feature;
import org.pitest.plugin.FeatureParameter;
import org.pitest.plugin.FeatureSetting;

/**
 * The SPI factory for {@link ReuseHistory}: wires the shared keyer to the C3 identity, reads the
 * prior snapshot (mutants and per-class coverage fingerprints) from the SPI's {@code Reader}, and
 * hands the engine the SPI's {@code WriterFactory} for the read-modify-write. A missing or malformed
 * prior degrades to "reuse nothing" — reuse is an optimisation, so its failure mode is slower, never
 * wrong.
 */
public final class ReuseHistoryFactory implements HistoryFactory {

    @Override
    public History makeHistory(HistoryParams params, WriterFactory output, Optional<Reader> input) {
        Collection<String> classPathElements = params.data().getClassPathElements();
        // The production closure walks the mutation targets; the test closure (P6.3) walks every
        // directory classpath element (test classes + fixtures + production) with jars as leaves.
        ClassPathIndex index = ClassPathIndex.of(
                params.data().getMutationClassPaths().code().stream()
                        .map(ClassName::asJavaName)
                        .collect(Collectors.toList()),
                classPathElements);
        ClassPathIndex testIndex =
                ClassPathIndex.of(ClassPathIndex.directoryClassNames(classPathElements), classPathElements);
        Function<MutationDetails, MutantKey> keyer =
                new BytecodeKeyer(index, new DefaultMutantIdentity());
        Baseline prior = input.map(ReuseHistoryFactory::readPrior).orElse(Baseline.of(Map.of()));
        return new ReuseHistory(
                keyer, new ReuseDecider(), prior.getResults(), prior.getFingerprints(), testIndex,
                verificationRate(params), System.err, output.create());
    }

    private static Baseline readPrior(Reader reader) {
        try {
            return Baseline.load(reader);
        } catch (IOException e) {
            // A malformed prior means "reuse nothing", never a crashed run.
            return Baseline.of(Map.of());
        }
    }

    /** The P6.5 {@code verifyRate} feature parameter, clamped to [0, 1]; absent/unparsable → 0 (off). */
    private static double verificationRate(HistoryParams params) {
        FeatureSetting setting = params.featureSettings().getSettingForFeature("bradley-reuse");
        if (setting == null) {
            return 0.0;
        }
        double rate = setting.getString("verifyRate").map(ReuseHistoryFactory::parseRate).orElse(0.0);
        return Math.max(0.0, Math.min(1.0, rate));
    }

    static double parseRate(String value) {
        try {
            double rate = Double.parseDouble(value);
            // NaN is "not a number" → 0 (off), per the contract's Failure behaviour; the [0,1] clamp
            // cannot reach NaN (Math.min/max propagate it), so NaN is handled here.
            return Double.isNaN(rate) ? 0.0 : rate;
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    @Override
    public String description() {
        return "bradley incremental reuse on the C3 identity";
    }

    @Override
    public Feature provides() {
        return Feature.named("bradley-reuse")
                .withOnByDefault(false)
                .withDescription("reuse unchanged mutants from the prior run's history")
                .withParameter(FeatureParameter.named("verifyRate")
                        .withDescription("fraction of reused mutants to re-run and verify (0..1, default 0)"));
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.annotations.StakeLevel;
import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.collect.ResultCollector;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.SarifWriter;
import bradley.pit.stake.Stake;
import bradley.pit.stake.StakeResolver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.MutationResultListenerFactory;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The SPI factory that wires the P5.5 collector to the P5.6 keyer, so a PIT run folds its results
 * into Bradley's model and persists them as a baseline. It also wires the P7.1 stake reader, so a
 * killing/covering test's {@code @Stake} significance reaches the findings (and the SARIF level).
 */
public final class CollectorListenerFactory implements MutationResultListenerFactory {

    @Override
    public MutationResultListener getListener(Properties props, ListenerArguments args) {
        ClassPathIndex index = ClassPathIndex.of(
                args.data().getMutationClassPaths().code().stream()
                        .map(ClassName::asJavaName)
                        .collect(Collectors.toList()),
                args.data().getClassPathElements());
        Function<MutationDetails, MutantKey> keyer =
                new BytecodeKeyer(index, new DefaultMutantIdentity());
        Function<String, byte[]> allBytes =
                ClassPathBytes.fromClasspath(args.data().getClassPathElements());
        Function<String, Stake> stakeReader =
                testIdentifier -> StakeResolver.ofTest(testIdentifier, allBytes);
        ResultCollector collector = new ResultCollector(keyer, stakeReader);
        String reportDir = args.data().getReportDir();
        return new MutationResultListener() {
            @Override
            public void runStart() {
                collector.runStart();
            }

            @Override
            public void handleMutationResult(ClassMutationResults classResults) {
                collector.handleMutationResult(classResults);
            }

            @Override
            public void runEnd() {
                collector.runEnd();
                if (reportDir != null) {
                    Path baselinePath = Path.of(reportDir, "baseline.jsonl");
                    Path sarifPath = Path.of(reportDir, "bradley.sarif");
                    try {
                        Baseline.of(collector.results()).write(baselinePath);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write baseline " + baselinePath, e);
                    }
                    try {
                        Files.writeString(sarifPath,
                                SarifWriter.write(collector.findings(), "bradley"),
                                StandardCharsets.UTF_8);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write sarif " + sarifPath, e);
                    }
                }
                failOnCritical(collector.findings());
            }
        };
    }

    /** Fails the run once a CRITICAL finding exists, after every mutant has been processed (O7). */
    static void failOnCritical(List<MutationFinding> findings) {
        if (StakeResolver.failsBuild(
                findings.stream().map(f -> f.stake().level()).collect(Collectors.toList()))) {
            throw new IllegalStateException("a CRITICAL @Stake finding failed the run");
        }
    }

    @Override
    public String name() {
        return "bradley";
    }

    @Override
    public String description() {
        return "bradley mutant result collector";
    }
}

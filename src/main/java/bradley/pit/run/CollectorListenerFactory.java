/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import bradley.pit.baseline.Baseline;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.collect.ResultCollector;
import bradley.pit.identity.DefaultMutantIdentity;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;
import org.pitest.mutationtest.ClassMutationResults;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.MutationResultListener;
import org.pitest.mutationtest.MutationResultListenerFactory;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The SPI factory that wires the P5.5 collector to the P5.6 keyer, so a PIT run folds its results
 * into Bradley's model and persists them as a baseline.
 */
public final class CollectorListenerFactory implements MutationResultListenerFactory {

    @Override
    public MutationResultListener getListener(Properties props, ListenerArguments args) {
        Function<String, byte[]> classBytes = classBytes(args.data().getClassPathElements());
        Function<MutationDetails, MutantKey> keyer =
                new BytecodeKeyer(classBytes, new DefaultMutantIdentity());
        ResultCollector collector = new ResultCollector(keyer);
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
                    try {
                        Baseline.of(collector.results()).write(baselinePath);
                    } catch (IOException e) {
                        throw new IllegalStateException("could not write baseline " + baselinePath, e);
                    }
                }
            }
        };
    }

    @Override
    public String name() {
        return "bradley";
    }

    @Override
    public String description() {
        return "bradley mutant result collector";
    }

    /** Searches the classpath's directories and jars for a class's bytes. */
    private static Function<String, byte[]> classBytes(Collection<String> classpath) {
        List<Function<String, byte[]>> sources = new ArrayList<>();
        for (String element : classpath) {
            Path path = Path.of(element);
            if (Files.isDirectory(path)) {
                sources.add(new ClassByteSource(path));
            } else if (Files.isRegularFile(path) && (element.endsWith(".jar") || element.endsWith(".zip"))) {
                sources.add(new JarClassByteSource(path));
            }
        }
        return className -> {
            for (Function<String, byte[]> source : sources) {
                try {
                    return source.apply(className);
                } catch (IllegalArgumentException missing) {
                    // not under this entry; try the next classpath element
                }
            }
            return null;
        };
    }
}

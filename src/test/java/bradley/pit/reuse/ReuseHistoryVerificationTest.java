/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.bytecode.ClosureHash;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.run.ClassPathIndex;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.BlockLocation;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.coverage.CoverageDatabase;
import org.pitest.coverage.TestInfo;
import org.pitest.mutationtest.DetectionStatus;
import org.pitest.mutationtest.MutationResult;
import org.pitest.mutationtest.MutationStatusTestPair;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

/**
 * Acceptance tests for the P6.5 self-verification flow in {@link ReuseHistory}, derived from
 * {@code docs/history/contracts/P6.5.md}. Each test names the contract row it encodes — {@code P6.5#O<n>} —
 * in its {@code spec:} line.
 */
class ReuseHistoryVerificationTest {

    private static final MutantKey KEY = MutantKey.of("h", "op", "d");
    private static final String CLASS = "com.example.T";

    private static final class Harness {
        final ReuseHistory history;
        final MutationDetails mutant;
        final ByteArrayOutputStream sink;
        final StringWriter output;

        Harness(ReuseHistory history, MutationDetails mutant, ByteArrayOutputStream sink, StringWriter output) {
            this.history = history;
            this.mutant = mutant;
            this.sink = sink;
            this.output = output;
        }

        String reported() {
            return sink.toString(StandardCharsets.UTF_8);
        }

        MutationResult fresh(DetectionStatus status, String killingTest) {
            return new MutationResult(mutant, new MutationStatusTestPair(1, status, killingTest));
        }
    }

    /** A history at {@code rate} whose single mutant reuses as KILLED and is sampled. */
    private static Harness harness(double rate) {
        byte[] bytes = minimalClass();
        ClassPathIndex index = ClassPathIndex.of(
                name -> name.equals(CLASS) ? bytes : null, name -> "jar", Set.of(CLASS));
        // The prior fingerprint must equal the current one for the decider to reuse; compute it with
        // the same machinery the engine uses, so the two always agree.
        String fingerprint = CoverageFingerprint.compute(List.of(ClosureHash.computeClass(
                index.getProjectClasses(), index.getJarHash(), index.getProjectClassNames(),
                index.getRtaPolicy(), CLASS)));
        MutationDetails mutant = mutant();
        Map<MutantKey, MutantResult> prior = Map.of(KEY, MutantResult.of(MutantStatus.KILLED, "T"));
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        StringWriter output = new StringWriter();
        ReuseHistory history = new ReuseHistory(
                md -> KEY, new ReuseDecider(), prior, Map.of(CLASS, fingerprint), index, rate,
                new PrintStream(sink, true, StandardCharsets.UTF_8), new PrintWriter(output));
        history.processCoverage(coverage());
        return new Harness(history, mutant, sink, output);
    }

    @Test
    void sampledMutantIsReRun() {
        // spec: P6.5#O2 — a would-be-reused mutant below the rate re-runs (NOT_STARTED), not skipped.
        Harness h = harness(1.0);
        MutationResult analysed = h.history.analyse(List.of(h.mutant)).get(0);
        assertFalse(analysed.getStatus().isDetected(),
                "a sampled mutant must be re-run, not reported as reused");
    }

    @Test
    void agreeingVerdictIsSilent() {
        // spec: P6.5#O3 — a sampled mutant whose fresh verdict matches the reused one reports nothing.
        Harness h = harness(1.0);
        h.history.analyse(List.of(h.mutant));
        h.history.recordResult(h.fresh(DetectionStatus.KILLED, "T"));
        assertEquals("", h.reported(), "an agreeing verdict must be silent");
    }

    @Test
    void differingVerdictIsReported() {
        // spec: P6.5#O4 — a sampled mutant whose fresh verdict differs is reported, naming the mutant's
        // location (class, method, line) and both verdicts.
        Harness h = harness(1.0);
        h.history.analyse(List.of(h.mutant));
        h.history.recordResult(h.fresh(DetectionStatus.SURVIVED, null));
        String reported = h.reported();
        assertTrue(reported.contains("KILLED") && reported.contains("SURVIVED"),
                "a differing verdict must be reported: " + reported);
        assertTrue(reported.contains("com.example.T.test:42"),
                "the report must name the mutant's class, method and line: " + reported);
    }

    @Test
    void summaryReportsTheMismatchCount() {
        // spec: P6.5 failure behaviour — a mismatch is reported with a summary count, not just per-mutant lines.
        Harness h = harness(1.0);
        h.history.analyse(List.of(h.mutant));
        h.history.recordResult(h.fresh(DetectionStatus.SURVIVED, null));
        h.history.close();
        assertTrue(h.reported().contains("1 of 1 sampled mutants changed verdict"),
                "a mismatch must produce a summary count: " + h.reported());
    }

    @Test
    void freshVerdictIsRecorded() {
        // spec: P6.5#O6 — a sampled mutant's fresh (not reused) verdict is what is recorded.
        Harness h = harness(1.0);
        h.history.analyse(List.of(h.mutant));
        h.history.recordResult(h.fresh(DetectionStatus.SURVIVED, null));
        h.history.close();
        assertTrue(h.output.toString().contains("\"s\":\"SURVIVED\""),
                "the fresh verdict must be recorded, not the stale reused one");
    }

    private static MutationDetails mutant() {
        Location location = new Location(ClassName.fromString(CLASS), "test", "()I");
        MutationIdentifier id = new MutationIdentifier(location, 0, "bradley.FIELD_WRITES");
        return new MutationDetails(id, "Fixture.java", "desc", 42, 0);
    }

    private static byte[] minimalClass() {
        org.pitest.reloc.asm.ClassWriter cw = new org.pitest.reloc.asm.ClassWriter(0);
        cw.visit(org.pitest.reloc.asm.Opcodes.V1_8, org.pitest.reloc.asm.Opcodes.ACC_PUBLIC,
                CLASS.replace('.', '/'), null, "java/lang/Object", null);
        org.pitest.reloc.asm.MethodVisitor mv =
                cw.visitMethod(org.pitest.reloc.asm.Opcodes.ACC_PUBLIC, "test", "()I", null, null);
        mv.visitCode();
        mv.visitInsn(org.pitest.reloc.asm.Opcodes.ICONST_0);
        mv.visitInsn(org.pitest.reloc.asm.Opcodes.IRETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static CoverageDatabase coverage() {
        TestInfo test = new TestInfo(CLASS, "T", 0, Optional.of(ClassName.fromString(CLASS)), 1);
        return new CoverageDatabase() {
            @Override
            public int testCount() {
                return 1;
            }

            @Override
            public Collection<TestInfo> getTestsForClass(ClassName clazz) {
                return clazz.asJavaName().equals(CLASS) ? List.of(test) : List.of();
            }

            @Override
            public Collection<TestInfo> getTestsForBlockLocation(BlockLocation block) {
                return List.of();
            }

            @Override
            public BigInteger getCoverageIdForClass(ClassName clazz) {
                return BigInteger.ONE;
            }

            @Override
            public ClassLines getCodeLinesForClass(ClassName clazz) {
                return new ClassLines(clazz, Set.of());
            }

            @Override
            public Set<ClassLine> getCoveredLines(ClassName clazz) {
                return Set.of();
            }

            @Override
            public Collection<ClassLines> getClassesForFile(String file, String className) {
                return List.of();
            }
        };
    }
}

/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.AccessPathResolver;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.TypeRole;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.config.ReportOptions;

/** The listener factory builds the run's access-path resolver (contract P8.6). */
class CollectorListenerFactoryAccessPathTest {

    @Test
    void accessPathResolverBuildsAResolverOverTheClasspath(@TempDir Path tempDir) {
        // spec: P8.6#O1, P8.6#I4 — the factory builds the run's access-path resolver from the
        // run's class paths; a class whose bytes are absent resolves unclassified and mutating.
        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(tempDir.toString()));
        ListenerArguments args =
                new ListenerArguments(null, null, null, null, 0L, false, options, List.of());

        AccessPathResolver resolver = CollectorListenerFactory.accessPathResolver(args, name -> null);
        AccessPathDecision decision = resolver.decide(
                "no.such.Type", "bradley.FIELD_WRITES", "removed the write to x");

        assertEquals(TypeRole.UNCLASSIFIED, decision.getTypeRole());
        assertEquals(ApplicabilityPolicy.MUTATE, decision.getPolicy());
    }
}

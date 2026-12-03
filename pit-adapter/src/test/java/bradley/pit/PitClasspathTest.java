/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Pins the assumptions this module is built on, against the artifact PIT actually ships.
 * These fail on a PIT upgrade that moves a hook or drops the relocation — which is the point.
 */
class PitClasspathTest {

    // oracle: `unzip -l pitest-1.30.2.jar` lists org/pitest/reloc/asm/ClassVisitor.class
    @Test
    void relocatedAsmIsOnTheCompileClasspath() throws Exception {
        final Class<?> visitor = Class.forName("org.pitest.reloc.asm.ClassVisitor");
        assertNotNull(visitor);
        assertTrue(visitor.getName().startsWith("org.pitest.reloc.asm"));
    }

    // oracle: pitest-1.30.2.jar listing contains the gregor engine and the test-plugin SPI
    @Test
    void gregorAndTestPluginSpiAreVisible() throws Exception {
        assertNotNull(Class.forName("org.pitest.mutationtest.engine.gregor.MethodMutatorFactory"));
        assertNotNull(Class.forName("org.pitest.testapi.TestPluginFactory"));
    }

    // oracle: `unzip -l pitest-entry-1.30.2.jar` lists ProjectMutationInterceptorFactory,
    // and the artifact is separate from pitest.jar — a plugin needing it must declare it.
    @Test
    void projectScopedHooksComeFromPitestEntry() throws Exception {
        assertNotNull(Class.forName("org.pitest.mutationtest.build.ProjectMutationInterceptorFactory"));
    }

    // oracle: pitest-1.30.2.pom declares org.ow2.asm:asm at compile scope, so the compiler accepts
    // the unrelocated package. This test records why assertNoUnrelocatedAsm exists; if it ever fails,
    // the hazard is gone and the guard can be revisited.
    @Test
    void unrelocatedAsmIsAlsoResolvable() throws Exception {
        assertNotNull(Class.forName("org.objectweb.asm.ClassVisitor"));
    }
}

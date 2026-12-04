package bradley.pit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ServiceLoader;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;

/** The Surface section of the contract, and nothing else: how PIT finds the mutator, and its name. */
class MutatorSurfaceTest {

    @Test
    void pitDiscoversTheMutatorThroughTheServiceLoader() {
        // oracle: PIT's Mutator static initialiser loads MethodMutatorFactory via ServiceLoader
        // (pitest 1.30.2, Mutator.java:55), so discovery is a service file, not a registration call.
        boolean found = StreamSupport
                .stream(ServiceLoader.load(MethodMutatorFactory.class).spliterator(), false)
                .anyMatch(m -> RemoveStreamFilterMutator.ID.equals(m.getName()));
        assertTrue(found, "the services file must name the mutator, or a user cannot select it");
    }

    @Test
    void advertisesTheIdTheContractPromises() {
        // oracle: docs/contracts/P1.5.md, Surface — the id is the string a user writes in mutators=
        assertEquals("bradley.REMOVE_STREAM_FILTER", new RemoveStreamFilterMutator().getName());
    }

    @Test
    void bothOperatorsAreSelectableById() throws Exception {
        // oracle: docs/contracts/P1.5.md (Surface) and the decision to ship two ids — a baseline must
        // record which removal semantics produced a mutant. Read from our own service file rather than
        // iterating ServiceLoader, which instantiates every PIT provider on the classpath and one of
        // PIT's own cannot be constructed that way.
        java.util.List<String> listed = java.util.List.of(
                java.nio.charset.StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(
                        getClass().getResourceAsStream("/META-INF/services/"
                                + MethodMutatorFactory.class.getName()).readAllBytes()))
                        .toString().trim().split("\\s+"));
        assertEquals(java.util.List.of(
                "bradley.pit.RemoveStreamFilterMutator",
                "bradley.pit.StrictRemoveStreamFilterMutator"), listed);
        assertEquals("bradley.REMOVE_STREAM_FILTER",
                Class.forName(listed.get(0)).getMethod("getName")
                        .invoke(Class.forName(listed.get(0)).getDeclaredConstructor().newInstance()));
        assertEquals("bradley.REMOVE_STREAM_FILTER_STRICT",
                Class.forName(listed.get(1)).getMethod("getName")
                        .invoke(Class.forName(listed.get(1)).getDeclaredConstructor().newInstance()));
    }

}

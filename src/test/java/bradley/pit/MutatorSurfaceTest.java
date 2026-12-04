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
        // spec: PIT's Mutator static initialiser loads MethodMutatorFactory via ServiceLoader
        // (pitest 1.30.2, Mutator.java:55), so discovery is a service file, not a registration call.
        boolean found = StreamSupport
                .stream(ServiceLoader.load(MethodMutatorFactory.class).spliterator(), false)
                .anyMatch(m -> RemoveStreamFilterMutator.ID.equals(m.getName()));
        assertTrue(found, "the services file must name the mutator, or a user cannot select it");
    }

    @Test
    void advertisesTheIdTheContractPromises() {
        // spec: docs/contracts/P1.5.md, Surface — the id is the string a user writes in mutators=
        assertEquals("bradley.REMOVE_STREAM_FILTER", new RemoveStreamFilterMutator().getName());
    }

    @Test
    void everyRemovalOperatorIsSelectableById() throws Exception {
        // spec: docs/contracts/P2.1.md (Surface) and P1.5's "two ids, not one id and a flag" — a
        // baseline must record which removal semantics produced a mutant. Read from our own service
        // file rather than iterating ServiceLoader, which instantiates every PIT provider on the
        // classpath and one of PIT's own cannot be constructed that way.
        final String[] listed = java.nio.charset.StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(
                getClass().getResourceAsStream("/META-INF/services/"
                        + MethodMutatorFactory.class.getName()).readAllBytes()))
                .toString().trim().split("\\s+", -1);
        final String[] ids = {
                RemoveStreamFilterMutator.ID, StrictRemoveStreamFilterMutator.ID,
                RemoveStreamSortedMutator.ID, StrictRemoveStreamSortedMutator.ID,
                RemoveStreamDistinctMutator.ID,
                RemoveStreamLimitMutator.ID, StrictRemoveStreamLimitMutator.ID,
                RemoveStreamSkipMutator.ID, StrictRemoveStreamSkipMutator.ID,
                SwapParamsMutator.ID, SwapAllMatchMutator.ID,
                RemoveChainedCallMutator.ID, StrictRemoveChainedCallMutator.ID,
                ExtremeVoidMutator.ID, ExtremeBooleanMutator.ID, ExtremeZeroMutator.ID,
                ExtremeEmptyMutator.ID, ExtremeNullMutator.ID,
        };
        assertEquals(ids.length, listed.length, "the services file must list every removal id");
        for (int i = 0; i < listed.length; i++) {
            assertEquals(ids[i], Class.forName(listed[i]).getMethod("getName")
                    .invoke(Class.forName(listed[i]).getDeclaredConstructor().newInstance()));
        }
    }

}

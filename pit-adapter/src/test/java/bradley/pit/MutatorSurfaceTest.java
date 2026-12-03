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
    void theSkeletonRefusesToMutate() {
        // oracle: this class's own javadoc — behaviour is absent until P1.5 is implemented
        RemoveStreamFilterMutator m = new RemoveStreamFilterMutator();
        try {
            m.create(null, null, null);
            throw new AssertionError("expected UnsupportedOperationException");
        } catch (UnsupportedOperationException expected) {
            // the skeleton is a skeleton
        }
    }
}

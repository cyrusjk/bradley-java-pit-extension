package bradley.pit;

import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Skeleton for P1.5. The identity below is the whole of the contract's Surface: PIT discovers this
 * class through {@code META-INF/services}, and the name is the string a user writes in
 * {@code mutators=}.
 *
 * <p>Behaviour is deliberately absent. {@link #create} throws so that misuse is loud rather than
 * silent, and the S3 tests must be red before any of this is implemented.
 */
public final class RemoveStreamFilterMutator implements MethodMutatorFactory {

    /** The identifier a user writes in {@code mutators=}; PIT indexes mutators by this name. */
    public static final String ID = "bradley.REMOVE_STREAM_FILTER";

    @Override
    public String getName() {
        return ID;
    }

    @Override
    public String getGloballyUniqueId() {
        return RemoveStreamFilterMutator.class.getName() + "_" + ID;
    }

    @Override
    public String description() {
        return "removed call to Stream.filter";
    }

    @Override
    public MethodVisitor create(MutationContext context, MethodInfo methodInfo, MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("P1.5: the operator is not implemented yet");
    }
}

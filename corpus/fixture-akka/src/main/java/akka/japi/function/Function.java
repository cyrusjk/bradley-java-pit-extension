package akka.japi.function;

/**
 * Corpus-only stand-in for Akka's {@code akka.japi.function.Function}: a SAM interface so the
 * combinators' erased descriptor ({@code (Lakka/japi/function/Function;)Lakka/stream/javadsl/Source;})
 * matches SWAP_MAP_AKKA.
 */
public interface Function<T, R> {

    R apply(T t) throws Exception;
}

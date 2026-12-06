package akka.stream.javadsl;

import akka.japi.function.Function;

/**
 * Corpus-only stand-in for Akka Streams' {@code Source}: same owner name and erased descriptors
 * ({@code (Lakka/japi/function/Function;)Lakka/stream/javadsl/Source;} and the {@code (I...)} merge
 * overload) so SWAP_MAP_AKKA matches it. Each combinator returns a tagged Source so the swap is
 * observably different.
 */
public abstract class Source<Out, Mat> {

    private final String tag;

    protected Source(String tag) {
        this.tag = tag;
    }

    public final String tag() {
        return tag;
    }

    public final <T> Source<T, Object> flatMapConcat(Function<? super Out, ? extends Source<T, Object>> f) {
        return Source.of("flatMapConcat");
    }

    public final <T> Source<T, Object> flatMapMerge(int parallelism, Function<? super Out, ? extends Source<T, Object>> f) {
        return Source.of("flatMapMerge");
    }

    public static <T> Source<T, Object> of(String tag) {
        return new Source<T, Object>(tag) {
        };
    }
}

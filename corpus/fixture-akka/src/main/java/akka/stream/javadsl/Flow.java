package akka.stream.javadsl;

import akka.japi.function.Function;

/**
 * Corpus-only stand-in for Akka Streams' {@code Flow}, mirroring {@code Source} so O5 (Flow mutates
 * the same as Source) is pinned.
 */
public abstract class Flow<In, Out, Mat> {

    private final String tag;

    protected Flow(String tag) {
        this.tag = tag;
    }

    public final String tag() {
        return tag;
    }

    public final <T> Flow<In, T, Object> flatMapConcat(Function<? super Out, ? extends Flow<In, T, Object>> f) {
        return Flow.of("flatMapConcat");
    }

    public final <T> Flow<In, T, Object> flatMapMerge(int parallelism, Function<? super Out, ? extends Flow<In, T, Object>> f) {
        return Flow.of("flatMapMerge");
    }

    public static <In, Out> Flow<In, Out, Object> of(String tag) {
        return new Flow<In, Out, Object>(tag) {
        };
    }
}

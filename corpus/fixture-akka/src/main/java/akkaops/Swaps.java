package akkaops;

import akka.stream.javadsl.Flow;
import akka.stream.javadsl.Source;

/** Akka flattening combinators: one method per site, so the corpus pins every owner and name. */
public final class Swaps {

    private Swaps() {
    }

    public static String sourceFlatMapConcat() {
        return Source.of("src").flatMapConcat(x -> Source.of("x")).tag();
    }

    public static String sourceFlatMapMerge() {
        return Source.of("src").flatMapMerge(7, x -> Source.of("x")).tag();
    }

    public static String flowFlatMapConcat() {
        return Flow.of("src").flatMapConcat(x -> Flow.of("x")).tag();
    }

    public static String flowFlatMapMerge() {
        return Flow.of("src").flatMapMerge(7, x -> Flow.of("x")).tag();
    }
}

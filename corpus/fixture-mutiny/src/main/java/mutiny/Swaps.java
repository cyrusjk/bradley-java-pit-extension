package mutiny;

import io.smallrye.mutiny.Multi;

/** Mutiny flattening combinators: one method per site, so the corpus pins every name. */
public final class Swaps {

    private Swaps() {
    }

    public static String multiFlatMap() {
        return Multi.of("src").flatMap(x -> Multi.of("x")).tag();
    }

    public static String multiConcatMap() {
        return Multi.of("src").concatMap(x -> Multi.of("x")).tag();
    }
}

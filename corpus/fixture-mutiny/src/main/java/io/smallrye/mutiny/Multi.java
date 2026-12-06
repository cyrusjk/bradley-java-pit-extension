package io.smallrye.mutiny;

import java.util.function.Function;

/**
 * Corpus-only stand-in for Mutiny's {@code Multi}: same owner name and same erased descriptor
 * ({@code (Ljava/util/function/Function;)Lio/smallrye/mutiny/Multi;}) so SWAP_MAP_MUTINY matches it,
 * but each combinator returns a tagged Multi so the swap is observably different without async
 * machinery.
 */
public interface Multi<T> {

    <R> Multi<R> flatMap(Function<? super T, ? extends Multi<? extends R>> f);

    <R> Multi<R> concatMap(Function<? super T, ? extends Multi<? extends R>> f);

    String tag();

    static <T> Multi<T> of(String tag) {
        return new Multi<T>() {
            @Override
            public <R> Multi<R> flatMap(Function<? super T, ? extends Multi<? extends R>> f) {
                return of("flatMap");
            }

            @Override
            public <R> Multi<R> concatMap(Function<? super T, ? extends Multi<? extends R>> f) {
                return of("concatMap");
            }

            @Override
            public String tag() {
                return tag;
            }
        };
    }
}

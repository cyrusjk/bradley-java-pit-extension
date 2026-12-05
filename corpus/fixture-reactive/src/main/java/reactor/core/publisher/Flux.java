package reactor.core.publisher;

import java.util.function.Function;

/**
 * Corpus-only stand-in for Reactor's {@code Flux}: same owner name and same erased descriptor
 * ({@code (Ljava/util/function/Function;)Lreactor/core/publisher/Flux;}) so SWAP_MAP matches it, but
 * each combinator returns a tagged Flux so the swap is observably different without async machinery.
 */
public abstract class Flux<T> {

    private final String tag;

    protected Flux(final String tag) {
        this.tag = tag;
    }

    public final String tag() {
        return tag;
    }

    public final <R> Flux<R> concatMap(final Function<? super T, ? extends Flux<? extends R>> f) {
        return Flux.of("concatMap");
    }

    public final <R> Flux<R> flatMap(final Function<? super T, ? extends Flux<? extends R>> f) {
        return Flux.of("flatMap");
    }

    public final <R> Flux<R> switchMap(final Function<? super T, ? extends Flux<? extends R>> f) {
        return Flux.of("switchMap");
    }

    public static <T> Flux<T> of(final String tag) {
        return new Flux<T>(tag) {
        };
    }
}

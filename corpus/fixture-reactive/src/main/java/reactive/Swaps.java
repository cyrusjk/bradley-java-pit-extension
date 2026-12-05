package reactive;

import io.reactivex.rxjava3.core.Flowable;
import io.reactivex.rxjava3.core.Observable;
import reactor.core.publisher.Flux;

/** Reactive flattening combinators: one method per site, so the corpus pins every owner and name. */
public final class Swaps {

    private Swaps() {
    }

    public static String fluxConcatMap() {
        return Flux.of("src").concatMap(x -> Flux.of("x")).tag();
    }

    public static String fluxFlatMap() {
        return Flux.of("src").flatMap(x -> Flux.of("x")).tag();
    }

    public static String fluxSwitchMap() {
        return Flux.of("src").switchMap(x -> Flux.of("x")).tag();
    }

    public static String observableConcatMap() {
        return Observable.of("src").concatMap(x -> Observable.of("x")).tag();
    }

    public static String flowableConcatMap() {
        return Flowable.of("src").concatMap(x -> Flowable.of("x")).tag();
    }
}

package io.reactivex.rxjava3.core;

import io.reactivex.rxjava3.functions.Function;

/** Corpus-only stand-in for RxJava 3's {@code Flowable} (same owner + erased descriptor). */
public abstract class Flowable<T> {

    private final String tag;

    protected Flowable(final String tag) {
        this.tag = tag;
    }

    public final String tag() {
        return tag;
    }

    public final <R> Flowable<R> concatMap(final Function<? super T, ? extends Flowable<? extends R>> f) {
        return Flowable.of("concatMap");
    }

    public final <R> Flowable<R> flatMap(final Function<? super T, ? extends Flowable<? extends R>> f) {
        return Flowable.of("flatMap");
    }

    public final <R> Flowable<R> switchMap(final Function<? super T, ? extends Flowable<? extends R>> f) {
        return Flowable.of("switchMap");
    }

    public static <T> Flowable<T> of(final String tag) {
        return new Flowable<T>(tag) {
        };
    }
}

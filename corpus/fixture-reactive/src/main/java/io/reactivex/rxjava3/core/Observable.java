package io.reactivex.rxjava3.core;

import io.reactivex.rxjava3.functions.Function;

/** Corpus-only stand-in for RxJava 3's {@code Observable} (same owner + erased descriptor). */
public abstract class Observable<T> {

    private final String tag;

    protected Observable(final String tag) {
        this.tag = tag;
    }

    public final String tag() {
        return tag;
    }

    public final <R> Observable<R> concatMap(final Function<? super T, ? extends Observable<? extends R>> f) {
        return Observable.of("concatMap");
    }

    public final <R> Observable<R> flatMap(final Function<? super T, ? extends Observable<? extends R>> f) {
        return Observable.of("flatMap");
    }

    public final <R> Observable<R> switchMap(final Function<? super T, ? extends Observable<? extends R>> f) {
        return Observable.of("switchMap");
    }

    public static <T> Observable<T> of(final String tag) {
        return new Observable<T>(tag) {
        };
    }
}

package io.reactivex.rxjava3.functions;

/** Corpus-only stand-in for RxJava 3's {@code Function} (the argument type of the combinators). */
@FunctionalInterface
public interface Function<T, R> {

    R apply(T t) throws Exception;
}

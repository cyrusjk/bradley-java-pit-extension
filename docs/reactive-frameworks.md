# Reactive framework coverage — grounded surface

Verified 2026-12-05 by `javap` against the real jars from Maven Central. This is the reference
data for the per-framework reactive operators (docs/agent/DESIGN.md C1 "data edit" + the reactive-specific
fault models); it exists so the operator tables are written from bytecode, not from memory.

The headline: the three-way flattening split (`concatMap`/`flatMap`/`switchMap`) is **not**
universal. It holds for Reactor, RxJava and Kotlin Flow; Akka Streams and Mutiny have only a
two-way split and no "switch" combinator. A forced universal abstraction would be wrong.

| Framework (version) | Owner (erased) | Flattening combinators | Function type | Switch? |
|---|---|---|---|---|
| Reactor (3.7.6) | `reactor/core/publisher/Flux` | `concatMap` / `flatMap` / `switchMap` | `java.util.function.Function` | yes |
| RxJava 3 (3.1.10) | `io/reactivex/rxjava3/core/Observable`, `Flowable` | `concatMap` / `flatMap` / `switchMap` | `io.reactivex.rxjava3.functions.Function` | yes |
| Akka Streams (2.6.20) | `akka/stream/javadsl/Source`, `Flow` | `flatMapConcat` / `flatMapMerge(int, …)` | `akka.japi.function.Function` | no |
| Mutiny (3.3.2) | `io/smallrye/mutiny/Multi` | `flatMap` / `concatMap` (+ `onItem().transformToMultiAnd…`) | `java.util.function.Function` | no |
| Kotlin Flow (1.11.0) | `kotlinx/coroutines/flow/FlowKt` (static) | `flatMapConcat` / `flatMapMerge(int, …)` / `flatMapLatest` | `kotlin.jvm.functions.Function2` (suspend) | yes |

## The four ways the frameworks actually differ

1. **Combinator arity.** Three-way (`concat`/`flat`/`switch`) only in Reactor, RxJava, Kotlin Flow.
   Akka and Mutiny are two-way: Akka `flatMapConcat` ⇄ `flatMapMerge`, Mutiny `flatMap` ⇄
   `concatMap`. The `SWAP_MAP` operator as built (P2.10) is a Reactor/RxJava concept; Akka and
   Mutiny need a two-way swap, not the same table.
2. **The function type.** Four distinct types: `java.util.function.Function` (Reactor, Mutiny),
   `io.reactivex.rxjava3.functions.Function` (RxJava), `akka.japi.function.Function` (Akka),
   `kotlin.jvm.functions.Function2` (Kotlin). The erased descriptor differs per framework, which is
   why the operator table is keyed per owner, not by method name alone.
3. **The call shape.** Reactor/RxJava/Mutiny/Akka combinators are **instance methods**
   (`invokevirtual`); Kotlin Flow's are **static extension functions** on `FlowKt` taking the
   `Flow` as argument 0 (`invokestatic`). Kotlin is a different opcode, owner, and receiver shape —
   it cannot sit in the same matcher as the other four.
4. **The "merge" arity.** Akka `flatMapMerge(int, Function)` and Kotlin `flatMapMerge(Flow, int,
   Function2)` take a mandatory parallelism `int`; Reactor/RxJava `flatMap` has no such argument
   (a separate `(Function, int)` overload). In Akka, `flatMapMerge` and `mapAsync` share the *same*
   erased descriptor `(ILakka/japi/function/Function;)L…Source;` — distinguishable only by method
   name, never by descriptor.

## Implications for operator design

- **Reactor + RxJava** (three-way, instance-method, `Function`-based): the current `SWAP_MAP`
  operator. Add the missing RxJava owners (`Single`/`Maybe`/`Completable`) as version-permitting.
- **Akka + Mutiny** (two-way, no switch): a *separate* two-way swap operator, or two rows in a
  two-combinator table. Akka's `akka.japi.function.Function` and int-parallelism arity mean its
  descriptors are not shared with any other framework.
- **Kotlin Flow** (three-way, static, suspend `Function2`): a genuinely different matcher
  (`invokestatic` on `FlowKt`, `Function2` + `Continuation`). It is JVM bytecode and mutatable, but
  it shares no descriptor, owner, or opcode with the other four — treat as its own operator family,
  not a fifth row in the same table.

## License note

Akka Streams is Apache-2.0 through **2.6.20**; 2.7.0 onward is BSL. This project is Apache-2.0, so
any Akka test dependency or grounded descriptor pins 2.6.20 (last Apache version). Mutiny
(3.3.2), kotlinx-coroutines (1.11.0), Reactor and RxJava are Apache-2.0 throughout.

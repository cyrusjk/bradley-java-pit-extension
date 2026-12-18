# Dependency-specific mutator survey

Candidates for mutation operators aimed at specific core/common dependencies (Spring, Apache
platforms, reactive libraries, …), in the spirit of the 2026-12-05 catalogue decision: ArcMutate
is a coverage checklist, the bar is *better* — domains they don't touch (environment, resilience)
plus richer operators where they do. Grounded in: ArcMutate's public docs (fetched 2026-12-17),
this repo's vetting findings (`docs/research/vetting-findings.md`, 10 scopes), and
`docs/history/decisions.md`. Not exhaustive; every candidate needs a census before a build
decision (see §Validate).

## ArcMutate's dependency-specific surface (parity reference)

| Plugin | Dependency-specific mutations | Notes |
|---|---|---|
| spring (1.1.3) | Annotation **removal**: `REMOVE_VALIDATION` (Min/Max/NotEmpty/Pattern), `REMOVE_SECURITY` (PreAuthorize/PostAuthorize/Secured/RolesAllowed/PreFilter/PostFilter), `REMOVE_RESPONSE` (ResponseStatus/…); group `SPRING`. Spring context cleared after each test; environment reset; annotations on abstract methods skipped by default | Removal only — **no parameter mutation anywhere** |
| kotlin | Null-safety operators (`KOTLIN_EXTRA`, `KOTLIN_NO_NULLS`, `KOTLIN_MULTI_NULL` — recorded in our DESIGN §9 kill list) | |
| groovy | Initial Groovy bytecode support (1.7.2) | language support, not mutators |
| android | Robolectric-oriented | killed in our DESIGN §9 (small audience) |
| base (1.8.0) | Reactor/RxJava type coverage inside generic operators (`REMOVE_FILTER`/`SKIP`/`SORTED`/`LIMIT`/`DISTINCT` on Flux/Mono/Observable/Flowable/Maybe) | our removal family is Stream-only — the documented scope gap |

## Substrate readiness

| Substrate | State | Evidence |
|---|---|---|
| Owner+descriptor call matching | **proven** | `SWAP_MAP` matches Flux/Observable/Flowable owners; `StreamStage` matches exact owner+descriptor |
| Env-site replacement | **proven** | env family (CHARSET/CLOCK/LOCALE/ENV_MISSING) ships and fires on corpora |
| Annotation attribute read+rewrite | **unproven** | parking-lot trigger: prove with one pack before committing to the pack model |
| Framework re-init per mutant | **unproven, costly** | needed for parameter mutation of some annotations (Spring context); parking lot: "CI-only, never the local loop" |

## Tier 1 — annotation-driven (removal + parameter mutation)

Maintainer rulings (2026-12-05, parking lot): potential value, **never in the default set**,
possibly a separate module; parameter mutation may need test re-init per iteration (tedious);
"are the annotations necessary, applied correctly" is an adjacent analysis feature.

| Library | Mutation-worthy behaviour | Mechanism | ArcMutate parity | Reach evidence |
|---|---|---|---|---|
| Spring Framework/Boot | @Transactional (readOnly flip), @Cacheable (cacheNames), @Async, @Scheduled (cron), security/validation/response annotations | attribute rewrite; context re-init for some | removal: parity gap closed by their REMOVE_*; **parameters: nobody has it** | spring core-util scope: zero predicate/reactive reach, but screening/chain/field-write/swap/vararg fire; annotation sites not censused |
| Jakarta/Javax Validation | @Min/@Max bound shifts, @NotNull/@Pattern presence | attribute rewrite | removal: they have it; bounds: nobody | validation annotations common across corpora; not censused |
| JPA/Hibernate | @Transactional/@Entity/@Column semantics | attribute rewrite + re-init | none | not censused |
| Jackson | @JsonProperty/@JsonIgnore/@JsonFormat serialisation behaviour | attribute rewrite (cheap — no framework re-init for most) | none (their Jackson angle is generic operators only) | field-write/chain/swap/vararg already reach databind-core (7,096 mutants) |
| Resilience4j / Hystrix | @TimeLimiter/@CircuitBreaker/@Retry timeout+retry counts | attribute rewrite | **none — "resilience" is a named non-touch domain** (2026-12-05 decision) | not censused |
| Scheduling (Quartz/@Scheduled), caching (Ehcache/@Cacheable) | cron shifts, cache-name changes | attribute rewrite + re-init | none | not censused |

## Tier 2 — reactive/stream type extension (proven substrate)

| Library | Gap | Mechanism |
|---|---|---|
| Reactor (Flux/Mono), RxJava 2/3, Mutiny, Akka Streams | Removal family (filter/skip/sorted/limit/distinct) is Stream-only; ArcMutate covers reactive receivers | owner+descriptor entries per stage — same pattern as `SWAP_MAP`; then `REMOVE_STREAM_*` → `REMOVE_*` rename (decisions.md 2026-12-04 trigger) |

## Tier 3 — env/IO-default extension (proven substrate, census first)

Census tracks 5 patterns (`Charset.defaultCharset(`, `System.getenv(`, `Locale.getDefault(`,
`System.currentTimeMillis`, `System.nanoTime`). **`System.getProperty` sites are not censused and
no property mutator exists** — the extensible seam, if reach justifies it. True env *values*
cannot vary per mutant (process-level, minions inherit parent env); only read-site mutation is
bytecode-reachable.

| Library | Env-adjacent sites | Reach evidence |
|---|---|---|
| Apache Commons Configuration | `System.getenv` in `SystemConfiguration` — "construct-dense ENV_MISSING subject" (vetting plan) | planned, not run |
| JGit (`org.eclipse.jgit.util`) | 10 env-family sites named in plan | planned |
| Netty (buffer-util) | charset codecs | tiny: CHARSET_ASCII/ISO 2+2 SURVIVED, CLOCK_EPOCH 1 killed of 6 |
| Jackson (databind-core) | date/time/locale plan note | **zero** locale/charset reach on scoped packages |
| Guava (base-escape) | default charset/locale | **zero by convention** (explicit charsets/Locale.ROOT); nanoTime 32 sites |
| Conductor (core-engine) | currentTimeMillis 60+ sites | CLOCK_EPOCH 13 KILLED / 36 SURVIVED — the family's only real kill evidence; ENV_MISSING 2 SURVIVED |

## Tier 4 — generated/bytecode-adjacent

Lombok (`@Data`/`@EqualsAndHashCode` — DESIGN §5 relocate-to-generating-annotation; vendor
filters are the cautionary case), AutoValue, MapStruct, Dagger/Guice (DI re-init). Classification
surface exists (P8.6 typeRole); no mutators aimed at them yet.

## Tier 5 — concurrency/time (proven substrate)

Netty (nanoTime 32 sites), Guava (Ticker/Stopwatch), conductor (currentTimeMillis) — CLOCK_EPOCH
is the only env-family mutator with kill evidence; §5 changed-defaults supplement is the pending
evidence path for the rest.

## Validate (per candidate, before any build)

1. Census executable sites (exclude `<clinit>`/static initialisers — conductor's only
   `Predicate.and` site sits there and PIT generates no `<clinit>` mutants: 0 of 4,390+3,721
   records), with the PIT `Glob` `+`-escaping workaround for nested classes.
2. Kill evidence from the vetting scopes where the library already appears.
3. For parameter mutation: re-init cost per mutant (CI-only?) and framework-version rot risk.
4. Removal packs first (cheap attribute drop), parameters second (harder half), per the
   parking-lot trigger: prove the generic ASM read+rewrite with one pack (Spring) before the
   pack model.
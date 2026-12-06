# Operator table

Generated from the registered {@code MethodMutatorFactory} entries; do not edit by
hand — run {@code ./gradlew generateOperatorTable}. `Operator` is the key for
{@code mutators=}.

| Operator | Family | Description |
|---|---|---|
| `bradley.ADD_LAST_VARARG` | vararg | added a copy of the last varargs argument (one more trailing element) |
| `bradley.CHARSET_ASCII` | env | replaced the default charset with US-ASCII |
| `bradley.CHARSET_ISO_8859_1` | env | replaced the default charset with ISO-8859-1 |
| `bradley.CLOCK_EPOCH` | env | replaced the current time with the epoch |
| `bradley.ENV_MISSING` | env | replaced the environment read with 'unset' |
| `bradley.FIELD_WRITES` | field | removed the write to a non-static field (value and target still evaluated) |
| `bradley.FIELD_WRITES_STRICT` | field | removed the write to a non-static field and its value expression |
| `bradley.LOCALE_TURKISH` | env | replaced the default locale with Turkish (tr_TR) |
| `bradley.REMOVE_CHAINED_CALL` | chain | removed a chained method call |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | chain | removed a chained method call and its argument |
| `bradley.REMOVE_LAST_VARARG` | vararg | dropped the last varargs argument (last element of the trailing array) |
| `bradley.REMOVE_PREDICATE_AND` | predicate | removed a Predicate.and clause (the right operand no longer applies) |
| `bradley.REMOVE_PREDICATE_NEGATION` | predicate | removed the Predicate negation (negate()/not()) |
| `bradley.REMOVE_PREDICATE_OR` | predicate | removed a Predicate.or clause (the right operand no longer applies) |
| `bradley.REMOVE_STREAM_DISTINCT` | stream | removed the Stream.distinct stage |
| `bradley.REMOVE_STREAM_FILTER` | stream | removed the Stream.filter stage |
| `bradley.REMOVE_STREAM_FILTER_STRICT` | stream | removed the Stream.filter stage and its argument |
| `bradley.REMOVE_STREAM_LIMIT` | stream | removed the Stream.limit stage |
| `bradley.REMOVE_STREAM_LIMIT_STRICT` | stream | removed the Stream.limit stage and its argument |
| `bradley.REMOVE_STREAM_SKIP` | stream | removed the Stream.skip stage |
| `bradley.REMOVE_STREAM_SKIP_STRICT` | stream | removed the Stream.skip stage and its argument |
| `bradley.REMOVE_STREAM_SORTED` | stream | removed the Stream.sorted stage |
| `bradley.REMOVE_STREAM_SORTED_STRICT` | stream | removed the Stream.sorted stage and its argument |
| `bradley.SCREENING_BOOLEAN` | screening | replaced the entire body with false |
| `bradley.SCREENING_EMPTY` | screening | replaced the entire body with an empty value |
| `bradley.SCREENING_NULL` | screening | replaced the entire body with null |
| `bradley.SCREENING_VOID` | screening | removed the entire body of the method |
| `bradley.SCREENING_ZERO` | screening | replaced the entire body with zero |
| `bradley.SWAP_ALL_MATCH` | swap | swapped Stream.allMatch with anyMatch |
| `bradley.SWAP_MAP` | reactive | swapped a reactive map combinator (concatMap/flatMap/switchMap) for another |
| `bradley.SWAP_MAP_AKKA` | akka | swapped an Akka Streams flattening combinator (flatMapConcat/flatMapMerge) for the other |
| `bradley.SWAP_MAP_MUTINY` | mutiny | swapped a Mutiny Multi flattening combinator (flatMap/concatMap) for the other |
| `bradley.SWAP_PARAMS` | swap | swapped the order of the last two arguments |
| `bradley.SWAP_PREDICATE_AND` | predicate | swapped Predicate.and for Predicate.or |
| `bradley.SWAP_PREDICATE_OR` | predicate | swapped Predicate.or for Predicate.and |

# Operator table

Generated from the registered {@code MethodMutatorFactory} entries; do not edit by
hand — run {@code ./gradlew generateOperatorTable}. `Operator` is the key for
{@code mutators=}.

| Operator | Family | Intent | Description |
|---|---|---|---|
| `bradley.ADD_LAST_VARARG` | vararg | defect-finding | added a copy of the last varargs argument (one more trailing element) |
| `bradley.CHARSET_ASCII` | env | defect-finding | replaced the default charset with US-ASCII |
| `bradley.CHARSET_ISO_8859_1` | env | defect-finding | replaced the default charset with ISO-8859-1 |
| `bradley.CLOCK_EPOCH` | env | defect-finding | replaced the current time with the epoch |
| `bradley.ENV_MISSING` | env | defect-finding | replaced the environment read with 'unset' |
| `bradley.EXTREME_BOOLEAN` | extreme | screening | replaced the entire body with false |
| `bradley.EXTREME_EMPTY` | extreme | screening | replaced the entire body with an empty value |
| `bradley.EXTREME_NULL` | extreme | screening | replaced the entire body with null |
| `bradley.EXTREME_VOID` | extreme | screening | removed the entire body of the method |
| `bradley.EXTREME_ZERO` | extreme | screening | replaced the entire body with zero |
| `bradley.FIELD_WRITES` | field | defect-finding | removed the write to a non-static field (value and target still evaluated) |
| `bradley.FIELD_WRITES_STRICT` | field | defect-finding | removed the write to a non-static field and its value expression |
| `bradley.LOCALE_TURKISH` | env | defect-finding | replaced the default locale with Turkish (tr_TR) |
| `bradley.REMOVE_CHAINED_CALL` | chain | defect-finding | removed a chained method call |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | chain | defect-finding | removed a chained method call and its argument |
| `bradley.REMOVE_LAST_VARARG` | vararg | defect-finding | dropped the last varargs argument (last element of the trailing array) |
| `bradley.REMOVE_PREDICATE_AND` | predicate | defect-finding | removed a Predicate.and clause (the right operand no longer applies) |
| `bradley.REMOVE_PREDICATE_NEGATION` | predicate | defect-finding | removed the Predicate negation (negate()/not()) |
| `bradley.REMOVE_PREDICATE_OR` | predicate | defect-finding | removed a Predicate.or clause (the right operand no longer applies) |
| `bradley.REMOVE_STREAM_DISTINCT` | stream | defect-finding | removed the Stream.distinct stage |
| `bradley.REMOVE_STREAM_FILTER` | stream | defect-finding | removed the Stream.filter stage |
| `bradley.REMOVE_STREAM_FILTER_STRICT` | stream | defect-finding | removed the Stream.filter stage and its argument |
| `bradley.REMOVE_STREAM_LIMIT` | stream | defect-finding | removed the Stream.limit stage |
| `bradley.REMOVE_STREAM_LIMIT_STRICT` | stream | defect-finding | removed the Stream.limit stage and its argument |
| `bradley.REMOVE_STREAM_SKIP` | stream | defect-finding | removed the Stream.skip stage |
| `bradley.REMOVE_STREAM_SKIP_STRICT` | stream | defect-finding | removed the Stream.skip stage and its argument |
| `bradley.REMOVE_STREAM_SORTED` | stream | defect-finding | removed the Stream.sorted stage |
| `bradley.REMOVE_STREAM_SORTED_STRICT` | stream | defect-finding | removed the Stream.sorted stage and its argument |
| `bradley.SWAP_ALL_MATCH` | swap | defect-finding | swapped Stream.allMatch with anyMatch |
| `bradley.SWAP_MAP` | reactive | defect-finding | swapped a reactive map combinator (concatMap/flatMap/switchMap) for another |
| `bradley.SWAP_MAP_AKKA` | akka | defect-finding | swapped an Akka Streams flattening combinator (flatMapConcat/flatMapMerge) for the other |
| `bradley.SWAP_MAP_MUTINY` | mutiny | defect-finding | swapped a Mutiny Multi flattening combinator (flatMap/concatMap) for the other |
| `bradley.SWAP_PARAMS` | swap | defect-finding | swapped the order of the last two arguments |
| `bradley.SWAP_PREDICATE_AND` | predicate | defect-finding | swapped Predicate.and for Predicate.or |
| `bradley.SWAP_PREDICATE_OR` | predicate | defect-finding | swapped Predicate.or for Predicate.and |

# G2 hand-read — one generated extreme mutant, beside the verifier's verdict

**Gate:** G2 (human sign-off) · **Operator:** `bradley.EXTREME_ZERO` · **Contract:** P2.4, row I3
(type-correct)

G2 is "a human reads one generated class by hand and agrees the verifier's verdict is right". This
is the material for that read. Nothing below is asserted by a test — it is a dump of what the
operator emitted, plus what the JVM said about it.

## The input

`build/g2`… source of the fixture (`src/test/java/bradley/pit/G2Fixture.java`, temporary, deleted
after this dump):

```java
final class G2Fixture {
    static Integer boxedInt()    { return 42; }
    static Long    boxedLong()   { return 42L; }
    static Double  boxedDouble() { return 42.5; }
}
```

Three methods, one class, three widths, all *boxed* returns. Boxed is the interesting case for I3:
the zero must reach the stack as the primitive width and then go through `valueOf`, because an
`int` zero left on the stack where the descriptor says `Ljava/lang/Integer;` fails verification.

## What the operator emitted

Each mutant class below is the fixture with exactly one method's body replaced. `javap -c -p`:

### `boxedInt` mutated

```
static java.lang.Integer boxedInt();
  Code:
     0: iconst_0
     1: invokestatic  #19   // Method java/lang/Integer.valueOf:(I)Ljava/lang/Integer;
     4: areturn

static java.lang.Long boxedLong();
  Code:
     0: ldc2_w        #22   // long 42l
     3: invokestatic  #28   // Method java/lang/Long.valueOf:(J)Ljava/lang/Long;
     6: areturn

static java.lang.Double boxedDouble();
  Code:
     0: ldc2_w        #31   // double 42.5d
     3: invokestatic  #37   // Method java/lang/Double.valueOf:(D)Ljava/lang/Double;
     6: areturn
```

### `boxedLong` mutated

```
static java.lang.Long boxedLong();
  Code:
     0: lconst_0
     1: invokestatic  #26   // Method java/lang/Long.valueOf:(J)Ljava/lang/Long;
     4: areturn
```

### `boxedDouble` mutated

```
static java.lang.Double boxedDouble();
  Code:
     0: dconst_0
     1: invokestatic  #35   // Method java/lang/Double.valueOf:(D)Ljava/lang/Double;
     4: areturn
```

In each class the *other two* methods are byte-for-byte the original body — one mutant per method
(I4), whole-body replacement, no partial edit.

## The verifier's verdict

Run in a fresh JVM with `-Xverify:all`, loading each dumped class and calling all three methods:

| mutant class | `boxedInt()` | `boxedLong()` | `boxedDouble()` | verdict |
|---|---|---|---|---|
| `boxedInt` mutated | `0` (`Integer`) | `42` (`Long`) | `42.5` (`Double`) | loads + verifies + runs |
| `boxedLong` mutated | `42` (`Integer`) | `0` (`Long`) | `42.5` (`Double`) | loads + verifies + runs |
| `boxedDouble` mutated | `42` (`Integer`) | `42` (`Long`) | `0.0` (`Double`) | loads + verifies + runs |

## What the human is agreeing to

Read the two tables against P2.4 I3: *"The returned value has the declared return type (or is
`null`/the empty instance where the lattice says so)."*

- Each mutated method's `areturn` operand is the boxed result of `valueOf` on the correct primitive
  width — `iconst_0`/`I`, `lconst_0`/`J`, `dconst_0`/`D` — so the declared type is satisfied and the
  verifier agrees.
- The lattice value is the zero of the *declared* width, not a collapsed `int` zero (O4's trap).
- The body is gone, not supplemented (I2): there is no residual `ldc 42` before the constant.

Sign-off: ☐ read by hand, agrees with the verifier's verdict (contract row I3).

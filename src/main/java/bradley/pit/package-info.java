/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The PIT-facing package family.
 *
 * <p>Nothing outside {@code bradley.pit.*} may reference a PIT type, and every class here compiles
 * against {@code org.pitest.reloc.asm}. The product is a suite of PIT plugins: select Bradley
 * operators through PIT's {@code mutators=} and enable the features with
 * {@code --features +bradley(...)} / {@code +bradley-reuse(...)}.
 *
 * <p>Operator families: {@code frame} (the C2 operand-stack model and call-rewrite bases),
 * {@code stream} (stream-stage removals), {@code chain} (builder-chain removal), {@code swap}
 * (argument and predicate permutation), {@code screening} (whole-body constant replacement),
 * {@code env} (implicit environment reads), {@code predicate} (predicate combinator changes),
 * {@code vararg} (trailing varargs count), {@code reactive} (map-stage swaps, with {@code akka}
 * and {@code mutiny} bindings), and {@code field} (field-write removal).
 *
 * <p>Policy and reporting: {@code annotations} (the user-facing test annotations),
 * {@code annotation} (the discovery/interpretation seam), {@code stake}, {@code survivable},
 * {@code domain} and {@code scope} (annotation policy); {@code report} (HTML, SARIF, config and
 * explain trace), {@code taxonomy} helpers in {@code report}, and {@code accesspath} (the type /
 * operator applicability model); {@code history}, {@code baseline}, {@code metrics} and
 * {@code reuse} (longitudinal state and incremental reuse); {@code identity} and {@code bytecode}
 * (stable mutant keys); {@code collect}, {@code run}, {@code sets} and {@code profile} (run wiring
 * and configuration).
 */
@org.jspecify.annotations.NullMarked
package bradley.pit;

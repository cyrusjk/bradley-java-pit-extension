/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * {@code @Survivable} resolution (contract P7.2): reads the acknowledged mutation scope from test
 * bytecode, attributes it to its declaring test element and that element's {@code @Domain}
 * labels, and validates operator names against the run's configured universe. Acknowledged
 * mutants leave the totals and belong to the survivable report section.
 */
package bradley.pit.survivable;

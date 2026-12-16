/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The reporting surface: the TOML configuration ({@code bradley.toml}), the effective-policy
 * explain trace, the finding model, the HTML report ({@code bradley-report.html}), SARIF output
 * ({@code bradley.sarif}) and the taxonomy/remediation rules that tell a reviewer how to read a
 * result.
 *
 * <p>A finding is one mutant with its key, location, status, stake and domains. Non-killed
 * results carry a taxonomy class and a reviewer action: SURVIVED means write a test,
 * UNFALSIFIABLE means not assertable (reflective/generated), INEFFECTIVE means equivalent by
 * construction, DEAD means delete the code. Configuration keys are closed: an unknown key fails
 * loudly.
 */
package bradley.pit.report;

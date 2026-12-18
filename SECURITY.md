# Security policy

## Supported versions

| Version | Supported |
|---|---|
| 0.1.x (current pre-release line) | ✅ |
| older | ❌ |

## Reporting a vulnerability

Report vulnerabilities privately through GitHub's private vulnerability reporting:

<https://github.com/cyrusjk/bradley-java-pit-extension/security/advisories/new>

Please do not open a public issue for a security problem. Include the affected version, the
mutator or feature involved, a minimal reproduction (the code being mutated and the run
command) and the observed impact.

## Scope

Bradley is a PIT plugin suite; the mutation engine is [PIT](https://github.com/hcoles/pitest).
Vulnerabilities in Bradley's own code (mutators, listener, reports, history/reuse, config and
annotation handling) are in scope. Issues in PIT, the JDK or your own test suite should be
reported to those projects.

## What guards this repository

- CodeQL analysis on every push and pull request (`.github/workflows/codeql.yml`).
- Dependabot version and security updates; the Gradle dependency graph is submitted on every
  push to `main`.
- OpenSSF Scorecard on pushes to `main` and weekly.
- SpotBugs, PMD, Error Prone/NullAway, forbidden-apis and the project gates in
  `./gradlew verify`.

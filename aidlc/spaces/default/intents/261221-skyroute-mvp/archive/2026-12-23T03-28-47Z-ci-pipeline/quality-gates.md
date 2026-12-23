# Quality Gates - phase 0

A pull request merges into `main` only when every required check passes. A failing check blocks the merge; thresholds are never lowered to make a check pass (team.md Testing Posture).

## Required checks on `main`

To add in the ruleset after the first pull request has run them (owner's answer Q3, "All seven"):

| Check | Workflow | Blocks the merge when |
| --- | --- | --- |
| `gateway-result` | `ci-api-gateway.yml` | formatting is off, a test fails, a coverage floor is missed, or the image has a critical vulnerability with a fix |
| `search-result` | `ci-search-service.yml` | same |
| `ignav-result` | `ci-provider-ignav.yml` | same |
| `frontend-result` | `ci-frontend.yml` | lint or format fails, a test fails, the build fails, axe finds a serious or critical violation, or the image has a critical vulnerability with a fix |
| `e2e-result` | `e2e.yml` | `scripts/verify.sh` fails: start-up over budget, search, trace, failure path or memory limits |
| `secret-scan` | `secret-scan.yml` | gitleaks finds a secret |
| `sonarcloud` | `sonar.yml` | the SonarCloud quality gate fails (owner's answer Q2) or the analysis cannot run |

Each new service in a later phase adds its own `ci-<service>.yml` with a `<service>-result` check, added to the required list and to `sonar-project.properties` in the same pull request.

## Thresholds

| Gate | Threshold | Source |
| --- | --- | --- |
| Line coverage, each backend service | at least 70% | team.md Testing Posture |
| Line coverage, domain package of each service | at least 80% | team.md, project.md |
| Tests | all pass | team.md |
| Architecture | ArchUnit hexagonal rules pass | team.md Code Style |
| Formatting | Spotless (Palantir Java Format), ESLint and Prettier clean | team.md Code Style |
| Image vulnerabilities | no CRITICAL with a fix | NFR10.1 |
| Accessibility | no serious or critical axe violation | NFR14.1 |
| Secrets | none | NFR9.1, NFR9.2 |
| Static analysis | SonarCloud quality gate passes | team.md Testing Posture, NFR12.2 |
| Whole stack | `verify.sh` passes: core healthy within 180 s, the rest within 5 minutes, memory limits under 8 GB | NFR13.1, NFR13.2, NFR16.4 |

## Results of this phase

Build and Test ran every gate it could locally on 2026-12-21; all passed (`../build-and-test/test-results.md`). Not run locally: axe (no ChromeDriver on the machine), gitleaks and SonarCloud. Those three are verified by the first pull request's checks.

# Quality Gates - phase 1

A pull request merges into `main` only when every required check passes. A failing check blocks the merge; thresholds are never lowered to make a check pass (team.md Testing Posture).

## Required checks on `main`

All seven are required by the ruleset of the repository (read from GitHub on 2026-12-22; owner's answer Q3, "All seven"):

| Check | Workflow | Blocks the merge when |
| --- | --- | --- |
| `gateway-result` | `ci-api-gateway.yml` | formatting is off, a test fails, a coverage floor is missed, or the image has a critical vulnerability with a fix |
| `search-result` | `ci-search-service.yml` | same |
| `ignav-result` | `ci-provider-ignav.yml` | same |
| `frontend-result` | `ci-frontend.yml` | lint, format or types fail; a test or a coverage floor fails; the build fails; the built page holds a script; axe finds a violation; the container check fails; or the packages or the image have a critical vulnerability with a fix |
| `e2e-result` | `e2e.yml` | `scripts/verify.sh` or a browser test fails |
| `secret-scan` | `secret-scan.yml` | gitleaks finds a secret |
| `sonarcloud` | `sonar.yml` | the SonarCloud quality gate fails (owner's answer Q2) or the analysis cannot run |

Each new service in a later phase adds its own `ci-<service>.yml` with a `<service>-result` check, added to the required list and to `sonar-project.properties` in the same pull request.

## Thresholds

| Gate | Threshold | Source |
| --- | --- | --- |
| Line coverage, each backend service and the frontend | at least 70% | team.md Testing Posture; U4 NFR12.2 |
| Line coverage, domain package of each service and rules of the frontend | at least 80% | team.md, project.md; U4 NFR12.2 |
| Tests | all pass | team.md |
| Architecture | ArchUnit hexagonal rules pass | team.md Code Style |
| Formatting | Spotless (Palantir Java Format), ESLint and Prettier clean | team.md Code Style |
| Vulnerabilities in images and shipped packages | no CRITICAL with a fix | NFR10.1 |
| Accessibility | no serious or critical axe violation | NFR14.1 |
| Secrets | none | NFR9.1, NFR9.2 |
| Static analysis | SonarCloud quality gate passes | team.md Testing Posture, NFR12.2 |
| Whole stack | `verify.sh` passes: core healthy within 180 s, the rest within 5 minutes, memory limits under 8 GB | NFR13.1, NFR13.2, NFR16.4 |
| Browser flows | Playwright passes in Chromium and Firefox | U4 NFR12.1 |

## What the gates do not catch

- **SonarCloud issues of severity Blocker.** The quality gate looks at ratings, so six of them passed it in phase 1 and were fixed afterwards (pull request 21). Until the gate changes, the review of each phase looks for them.
- **Speed.** `scripts/measure-search.sh` runs locally, not in CI. The k6 test arrives in phase 2.
- **The real Ignav.** No test calls it. Its answers and times were checked by hand.
- **The human review.** The ruleset asks for no approval, because there is one developer: the author reads the full diff before merging.

## Results of this phase

Every check passed on `main` at `ca48650`, the last commit of phase 1, and on pull requests 20 to 22. SonarCloud shows no open Blocker or Critical issue there. Its analysis was skipped before pull request 20, because of the misspelled variable; it covers the whole repository since then. The results of each command are in `../build-and-test/test-results.md`.

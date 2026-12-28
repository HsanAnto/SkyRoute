# CI/CD Pipeline - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-design/performance-design.md` (load test), `security-design.md` (its eight steps), `reliability-design.md` (checks that change, quality gates), `scalability-design.md`, `infrastructure-specification.md`, `infrastructure-design-questions.md`, the workflows in `.github/workflows/`, `scripts/`, team Deployment, Testing Posture and Way of Working practices.

The workflows, required checks and gates stay. One more check runs inside the end-to-end job.

## Changes

| File | Change | Pull request |
| --- | --- | --- |
| `.github/workflows/ci-search-service.yml` | Its path pattern also includes the files of the two new stand-ins, because its contract tests read them | 2 |
| `.github/workflows/e2e.yml` | Its path pattern also includes `tests/`; new steps for the load test | 4 |
| `scripts/verify.sh` | See "Stack check" | 2 and 3 |
| `scripts/measure-search.sh` | Counts the answers with Ignav `OK`, not each `200` | 2 |
| `StandInAnswersTest` in `provider-ignav` | It counts the stand-in's answers (12 today) and checks each one: the new count and one row for each new answer | 4 |
| `scripts/load-test.sh`, `scripts/test-load-test.sh` | New: the load test and the test of its safety steps, the GitHub condition included | 4 |
| `tests/load/` | New: the k6 script, the settings file, the README | 4 |
| `.gitignore` | The folder of local results, `tests/load/results/` | 4 |

`scripts/require-stand-in.sh`, `ci-api-gateway.yml`, `ci-provider-ignav.yml`, `ci-frontend.yml`, `secret-scan.yml` and `sonar.yml` need no edit. `image-scan.yml` reads the images of every profile, so it covers k6 by itself, and Dependabot proposes its new versions like the others.

## Stages for a pull request

| Stage | What runs | Gate |
| --- | --- | --- |
| Formatting | Spotless in the services that change | Blocks |
| Tests | Unit, ArchUnit, contract and integration tests, with WireMock and Redis | Blocks |
| Stand-in files | Part of the contract tests of `search-service`: each answer is valid against C2 | Blocks |
| Coverage | JaCoCo: 80% domain, 70% service | Blocks |
| Static analysis | SonarCloud | As configured today |
| Image | Build, then Trivy on critical findings with a fix | Blocks |
| Secrets | gitleaks | Blocks |
| End to end | Tests of the safety checks, `verify.sh`, browser tests, short load test | Blocks |

## Stack check

`scripts/verify.sh`, new or changed steps marked:

1. The mode check, as today.
2. **Changed**: the two new time limits plus 800 ms for Redis are also shorter than the gateway's.
3. Memory limits. The sum now covers the new containers.
4. Start, Redis settings and airports, as today.
5. **Changed**: Bogota to Madrid gives `200 COMPLETE`, two offers, and the three sites `OK`.
6. **New**: Bogota to Barcelona gives offers of the three sites, one card with another site on it, and the three tags. From pull request 3, `X-Search-Summary` is not in the answer.
7. **New**: the same search again has Ignav and SerpApi from store and SkyRoute Air live.
8. **New**: the details of the SkyRoute Air offer answer `200`.
9. Only simulated calls, trace, store, offer details and links, as today. **Changed**: the trace of step 6 has a span for each site.
10. **New**, with pull request 3: every query of the new dashboard. It waits for two readings of Prometheus, at most 45 s.
11. **Changed**: after the Redis restart it waits for `COMPLETE`.
12. **Changed**: with the adapter stopped, `200 PARTIAL` with Ignav `ERROR`. Then the two stand-ins are stopped, and a new search answers `503`. The known link still answers.
13. All started again. **Changed**: `search-service` is restarted too. Memory use, as today.

Every step without a pull request beside it comes with pull request 2. The restart in step 13 closes the circuits: step 12 leaves up to 4 failed calls of Ignav among its last 10, and a second run of the check on the same service would open its circuit for whoever searches next.

## Load test

`scripts/load-test.sh complete` or `short`.

| | `complete` | `short` |
| --- | --- | --- |
| Where | The owner's computer | GitHub, after the browser tests |
| Stack | Its own; built, started and removed by the script | The one of the job |
| Outside GitHub | - | Also uses its own stack |
| Length | About 15 minutes, plus build and start | About 2.5 minutes |
| Results | `tests/load/results/`, and a table for the pull request | Table in the log and in the run's summary; files kept 30 days |

- The order of the steps is in the performance design and the safety steps in the security design.
- Each step is one run of k6 with its own targets. k6 ends with an error when a target or a check is missed; the script goes on with the next step and ends with an error.
- A safety step that fails ends the script at once, before any search.
- k6 prints its result as text, and the script stores it. The container has no folder to write to.
- The gateway's own measurement and the memory of the containers are read from inside the containers, as `verify.sh` does with the adapter.

### In `e2e.yml`

1. `scripts/test-load-test.sh`, next to the test of the mode check.
2. `scripts/load-test.sh short`, after the browser tests.
3. Upload of the results, always, for 30 days (NFR1.11).

Nothing repeats the step by itself. A person starts the job again when it looks like noise.

**Time of the job.** Its limit is 20 minutes. How long it takes today could not be read while designing. The new stack check steps add about 1.5 minutes and the load test 2.5. Pull request 2 shows the time with the new checks, before the load test is added. If less than 5 minutes are left then, the owner is asked how to go on. The limit, the test and the targets are not changed silently.

## Deployment, promotion and rollback

- Nothing is deployed in this intent. The Unit is done when its checks pass, the complete load test has passed and its result is in the pull request.
- One environment, so no promotion. Images are built in each run and not published.
- Four pull requests, in the order of the functional specification. They are reverted from the newest to the oldest, because 3 and 4 use what 2 brings.
- `search-service` starts to send `X-Search-Summary` in pull request 3, together with the gateway's part that removes it. So there is no version in which it reaches the browser.
- Rollback: see "Undoing the change" in `infrastructure-specification.md`, then run `verify.sh` of the earlier version.

## Secrets

- No secret is added to GitHub, to Compose or to the load test. `SONAR_TOKEN` stays the only repository secret.
- On GitHub there is no `.env`, so real calls are off by the default, and the mode check stops the run otherwise.

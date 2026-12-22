# CI/CD Pipeline - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-design/security-design.md` (check scripts), `performance-design.md`, `reliability-design.md` (quality gates), `infrastructure-specification.md`, `infrastructure-design-questions.md`, the workflows in `.github/workflows/`, `scripts/`, team Deployment, Testing Posture and Way of Working practices.

The workflows, required checks and gates stay as they are.

## Changes

| File | Change |
| --- | --- |
| `.github/workflows/ci-provider-ignav.yml` | Its path pattern also includes `infra/docker-compose/wiremock/ignav/`, because the adapter's tests use those files |
| `.github/workflows/e2e.yml` | One step before `verify.sh` that runs the test of the mode check |
| `scripts/require-stand-in.sh` | New: the mode check, used by the other scripts |
| `scripts/test-require-stand-in.sh` | New: its test |
| `scripts/verify.sh` | See "End-to-end check" |
| `scripts/measure-search.sh` | See "Measuring script" |

`ci-search-service.yml`, `ci-api-gateway.yml` and `ci-frontend.yml` run because `contracts/` or their service changes. They need no edit.

## Stages for a pull request

| Stage | What runs | Gate |
| --- | --- | --- |
| Formatting | Spotless in the three services | Blocks |
| Tests | Unit, ArchUnit, contract and integration tests; WireMock in the adapter, WireMock and Redis in `search-service` | Blocks |
| Stubs | Part of the adapter's tests: each stand-in answer is valid against the trimmed Ignav specification | Blocks |
| Coverage | JaCoCo: 80% domain, 70% service | Blocks |
| Static analysis | SonarCloud, through `sonar.yml` | As configured today |
| Image | Build, then Trivy on critical findings with a fix | Blocks |
| Secrets | gitleaks | Blocks |
| End to end | The mode check's test, then `verify.sh` | Blocks |

Tests of time limits use short limits given to the client, except one for each real default. This keeps the slow tests few.

## The mode check

`require-stand-in.sh` holds one function. It takes the lines of `IGNAV_REAL_API` from the resolved Compose settings and, when the adapter runs, from its container. It keeps nothing else of the settings, because they include the key.

| Found | Result |
| --- | --- |
| Every value is `false` | The script goes on |
| Any other value, no value in the Compose settings, or a running adapter whose value cannot be read | Error, with the steps to go back. Nothing was started, stopped or asked |
| Adapter not running | Only the Compose settings are checked, because the script starts it from them |

After it passes, the calling script exports `IGNAV_REAL_API=false`. The shell wins over `.env` in Compose, so an edit of `.env` during the run cannot turn real calls on.

The test replaces `docker` with a function that gives invented settings with a marker key. It covers off, on, `TRUE`, missing, a running container that differs from the settings or cannot be read, and that the marker is never printed.

## End-to-end check

`scripts/verify.sh`, new or changed steps marked:

1. **New**: the mode check, before anything else.
2. **New**: the five time limits, read from the resolved settings, are in order (performance design).
3. Memory limits, start times and Redis settings, as today. Stored results are cleared, which now covers links and claims.
4. Airports, as today.
5. Search BOG to MAD: `200`, two offers. **Changed**: both have `bookingLinkOnRequest`, and no answer contains a token.
6. **New**: the adapter's metrics show calls with `real="false"` and none with `real="true"`.
7. The trace of the search, as today.
8. The same search from the store and its offer details, as today.
9. **New**: a press on the first offer answers `200` with an `https` link. A second press gives the same link, and the adapter's count of link calls grew by exactly 1 over both.
10. **New**: a press on the second offer answers `200` with `available` false.
11. Redis restart, as today.
12. The adapter stopped: a new search answers `503`, as today. **New**: the link of step 9 still answers `200`.
13. Memory use, as today.

Step 12 needs the stored search of step 5 to survive the restart of step 11; Redis writes it every second, and it lives 30 minutes. Presses are found by the metrics of the adapter, read from inside its container. The new steps add about 10 s, inside the 20-minute limit of the job.

## Measuring script

`scripts/measure-search.sh` stays local. It starts with the mode check and loses its advice about raising the daily cap with real calls on. The limit for 20 searches at once goes from 3.8 s to 4.8 s. New measurements:

| Measurement | How | Target |
| --- | --- | --- |
| Known link | 100 presses on one offer | p95 under 200 ms |
| Cached search and offer details with a large result | A route whose answer has more than 200 itineraries and long tokens | p95 under 300 ms and 200 ms |
| Adapter's own work | The adapter's request times for 20 new searches of that route: the counts of its request histogram after them, minus the counts before. The stand-in's time is included, so the real figure is lower | p95 under 100 ms |
| Memory | 20 searches at once on a route whose answer is just under 5 MB | No out-of-memory error in the logs, no container restarted, and at least 15 answers `200` |

- The large answers are generated by the script and sent to WireMock's admin address from inside its container, because no port is published. They are removed when the script ends, also after an error.
- All searches are simulated calls and are given back, so the daily cap of 30 is enough: at most 20 run at once.
- In the memory run the normal time limits apply, and on a slow laptop some of the 20 may reach them and answer `503`. They are reported. With fewer than 15 answers the memory was not really tested, so the run fails.

## Deployment, promotion and rollback

- Nothing is deployed in this intent. The Unit is done when its checks pass and the phase demo runs on the local stack with the stand-in.
- One environment, so no promotion. Images are built in each run and not published.
- Rollback: see "Undoing the change" in `infrastructure-specification.md`, then run `verify.sh` of the earlier version.

## Real-key demo

It is not part of the pipeline. The owner runs it by hand (WF5) when there is a key. The pull request records it as pending until then.

## Secrets

- `IGNAV_API_KEY` is never added to GitHub. CI has no `.env`, so real calls are off by the Compose default, and the mode check would stop the run otherwise.
- `SONAR_TOKEN` stays the only repository secret.

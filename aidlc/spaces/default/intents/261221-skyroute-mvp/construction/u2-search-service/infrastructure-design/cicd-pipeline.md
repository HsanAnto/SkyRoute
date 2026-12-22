# CI/CD Pipeline - u2-search-service

Inputs: `construction/u2-search-service/nfr-design/reliability-design.md` (quality gates), `security-design.md`, `infrastructure-specification.md`, `infrastructure-design-questions.md`, the workflows in `.github/workflows/`, `scripts/verify.sh`, team Deployment, Testing Posture and Way of Working practices.

The workflows, required checks and gates of phase 0 stay. This Unit changes three of the files.

## Changes

| File | Change |
| --- | --- |
| `.github/workflows/ci-search-service.yml` | Its path filter also includes `infra/config/exchange-rates.yaml`, because a contract test checks that file against its schema, and `infra/docker-compose/docker-compose.yml`, because a test compares Redis versions |
| `scripts/verify.sh` | See "End-to-end check" |
| `scripts/measure-search.sh` | Adds cached search, airports, offer details and 20 different searches at once; local only. The 20 use a route kept for this check, BOG to SCL, on 20 dates; a second WireMock mapping answers that route after 1.5 s. The script deletes the stored results of earlier runs first |

`ci-api-gateway.yml` runs because its service changes, and `e2e.yml` because services, contracts, `infra/` and `scripts/` change. Neither needs editing.

## Stages for a pull request

| Stage | What runs | Gate |
| --- | --- | --- |
| Formatting | Spotless | Blocks |
| Tests | Unit, ArchUnit, contract, and integration tests with a Redis container and WireMock | Blocks |
| Coverage | JaCoCo: 80% domain, 70% service | Blocks |
| Static analysis | SonarCloud, through the existing `sonar.yml` | As configured today |
| Image | Build, then Trivy on critical findings with a fix | Blocks |
| Secrets | gitleaks | Blocks |
| End to end | `verify.sh` against the full stack | Blocks |

The Redis version in the tests is the one in the Compose file. A test reads the Compose file and fails when the two differ, so a Dependabot update cannot separate them.
The slow integration tests (3 s time limit, 60 s Redis outage) are few and share one Redis and one WireMock container, except the ones that stop Redis, which use their own.

## End-to-end check

`scripts/verify.sh` runs these steps, new or changed ones marked:

1. Memory limits and start times, as today. **New**: Redis reports a maximum of 80 MB and `volatile-ttl`.
2. **New**: delete the keys that start with `search:`. The volume now survives between runs, and a stored answer would skip the adapter and its trace. Counters are not touched.
3. **New**: `GET /airports?query=bog` answers `200` and includes `BOG`.
4. **Changed**: the search answers `200`, `COMPLETE`, two offers of `IGNAV`, `fromCache` false. The check no longer looks for the `stub_` prefix, because offer IDs are now opaque.
5. The trace has spans of the three services, as today.
6. **New**: the same search again answers `fromCache` true, and the offer details of its first offer answer `200`.
7. **New**: write a counter in `quota:VERIFY`, wait 2 s, restart Redis, read the counter, delete the hash. Then a search on a date of its own (31 days ahead; step 4 uses 30 and step 8 uses 32) answers `200` with `fromCache` false within 10 s of Redis being healthy.
8. **Changed**: stop the adapter and search a different date, so that no stored answer exists; expect `503 /problems/no-provider-available`. Then start the adapter again and wait until it is healthy.
9. Memory use, as today.

These steps add about 30 s to a run, inside the 20-minute limit of the job. The browser test joins with the search pages in U4.

## Deployment, promotion and rollback

- Nothing is deployed in this intent. The Unit is done when its checks pass and the demo runs on the local stack.
- There is one environment, so there is no promotion and no staged rollout. Images are built in each run and not published.
- Rollback: revert the squash commit on `main`, then rebuild and restart with `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build`. Without `--build` the reverted code would keep running. The counters stay in the volume.
- After a rollback, `verify.sh` of the earlier version confirms the stack works.

## Secrets

- No new secret. No provider key is used in CI: every provider answer comes from WireMock.
- `SONAR_TOKEN` stays the only repository secret.

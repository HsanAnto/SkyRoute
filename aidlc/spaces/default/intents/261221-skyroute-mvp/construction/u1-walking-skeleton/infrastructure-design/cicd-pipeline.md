# CI/CD Pipeline - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-design/reliability-design.md` (quality gates), `security-design.md` (secrets, supply chain), `performance-design.md`, `infrastructure-specification.md`, `infrastructure-design-questions.md` Q3, team Deployment, Testing Posture and Way of Working practices, `construction/u1-walking-skeleton/functional-design/rules.md` (BR4.1 to BR4.4).

## Workflows

| Workflow | Trigger | Paths that run its work |
| --- | --- | --- |
| `ci-api-gateway.yml` | Every pull request to `main`, push to `main` | `services/api-gateway/**`, `contracts/**`, the workflow file |
| `ci-search-service.yml` | Same | `services/search-service/**`, `contracts/**`, the workflow file |
| `ci-provider-ignav.yml` | Same | `services/provider-ignav/**`, `contracts/**`, the workflow file |
| `ci-frontend.yml` | Same | `frontend/**`, `contracts/**`, the workflow file |
| `e2e.yml` | Every pull request to `main` | `services/**`, `frontend/**`, `infra/**`, `contracts/**`, `scripts/**`, the workflow file |
| `secret-scan.yml` | Every pull request and push to `main` | all |
| `image-scan.yml` | Weekly schedule and manual dispatch; not a required check | none (scans the pinned third-party images; read-only contents permission, no secrets) |

### How path filters and required checks work together

A workflow filtered with `paths:` at trigger level does not start for an unrelated change and leaves its required check pending, which would block every documentation-only pull request. So no workflow filters at trigger level. Each workflow has three kinds of jobs:

1. `changes`: always runs; compares the pull request diff with the paths above (`git diff --name-only` against the merge base) and outputs `run: true|false`.
2. The work jobs (build, tests, scans): `needs: changes` and `if: needs.changes.outputs.run == 'true'`.
3. `result`: `needs` every job, `if: always()`; fails when any needed job failed or was cancelled, passes when they passed or were skipped by the condition.

Only the `result` job of each workflow (`gateway-result`, `search-result`, `ignav-result`, `frontend-result`, `e2e-result`, `secret-scan`) is a required check in the branch protection of `main`. A pull request that touches only `docs/` therefore merges with every result green and no build run.

## Service workflow stages (ordered)

1. Check out; set up Java 25 with Maven cache.
2. `./mvnw spotless:check` (formatting).
3. `./mvnw verify`: unit tests, ArchUnit, integration tests with Testcontainers and WireMock, contract checks against `contracts/`, JaCoCo report and floors (70% overall; 80% domain once the `domain` package has a class).
4. SonarCloud analysis (see "SonarCloud gate" below).
5. Build the image; Trivy scan, failing on critical findings with a fix available (NFR10.1).

## Frontend workflow stages (ordered)

1. Set up Node with npm cache; `npm ci`.
2. ESLint and Prettier check.
3. Vitest with Angular Testing Library, coverage report. The team's affirmed coverage floors are per backend service; no frontend floor is affirmed, so the frontend report is informative and SonarCloud tracks it.
4. Production build.
5. axe accessibility check of S0 on the built app, failing on serious or critical violations (NFR14.1).
6. Build the image; Trivy scan.

## End-to-end workflow (Q3)

1. Build the three service images and the frontend image.
2. Pull all third-party images (`docker compose pull`), so pull time is excluded from the start timings.
3. Run `scripts/verify.sh`, which:
   - checks that every Compose service has a memory limit and that the sum is under 8,192 MB;
   - starts `core`, then `apps` and `observability`, timing health against 180 s (core) and 5 minutes (apps), measured from the start command with images present;
   - happy path: sends one stub search through the gateway with a known lowercase correlation ID and checks a 200 C1 answer with two offers and the echoed ID; any 5xx in this step fails the run;
   - finds the trace in Jaeger by the `correlation.id` tag, polling every 2 s for at most 30 s (export is batched), and checks spans from gateway, stub and adapter;
   - failure path: stops the adapter and checks that the search answers `503 /problems/no-provider-available` with the echoed ID; here the 503 is the expected result, not a failure;
   - prints container memory use; exits non-zero on any failure.
4. Always collect `docker compose logs` as a workflow artifact; always tear the stack down.
5. Job timeout 20 minutes. Playwright joins this workflow in phase 1.

## SonarCloud gate

- Until the SonarCloud project exists, the analysis step does not run and the pull request says so (NFR12.2, external dependency map). It is not a required check yet.
- Once the project exists, the SonarCloud quality gate check that SonarCloud posts on the pull request becomes a required check in the branch protection of `main`, so a blocking issue blocks the merge.
- `SONAR_TOKEN` is stored both as an Actions secret and as a Dependabot secret, so Dependabot pull requests are analysed too.
- Pull requests from forks get no secrets; their analysis cannot run and the required check stays pending, so they cannot merge until the owner re-runs the change from a branch in the repository. This is accepted for a solo repository.

## Image scanning scope

- Repository-built images (three services, frontend): Trivy fails the build on critical findings with a fix available.
- Pinned third-party images (PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, WireMock, Collector, Jaeger, Prometheus, Grafana): scanned weekly by a scheduled `image-scan.yml` job that reports findings without blocking pull requests; a critical finding is fixed by bumping the pinned tag, which Dependabot proposes.

The browser span of the trace is checked by the Playwright test from phase 1; in phase 0 it is checked by hand at the skeleton checkpoint.

## Gates

| Stage | Gate | Blocks merge |
| --- | --- | --- |
| Formatting and lint | Spotless, ESLint, Prettier | Yes |
| Tests and architecture | JUnit, Testcontainers, ArchUnit, Vitest | Yes |
| Coverage | JaCoCo floors | Yes |
| Static analysis | SonarCloud quality gate | Yes, once the project exists (required check posted by SonarCloud) |
| Secrets | gitleaks | Yes (NFR9.2) |
| Vulnerabilities | Trivy critical with a fix, on repository-built images | Yes; third-party images reported weekly |
| Accessibility | axe | Yes |
| End to end | `scripts/verify.sh` | Yes |

Every row except SonarCloud reaches the merge through the `result` job of its workflow, which is the required check; a work job skipped because its paths did not change counts as passed inside `result`.

## Deployment, promotion and rollback

- No deployment in this intent: "deployed" means the stack runs on Compose and the end-to-end check passes.
- No environment promotion; images are built per run and not pushed to a registry.
- Rollback: revert the squash commit on `main` and restart the stack.
- Dependabot opens weekly pull requests for Maven, npm, Docker and GitHub Actions; they pass the same gates.

## Secrets in CI

- Phase 0 needs no runtime secret. `SONAR_TOKEN` is the only repository secret, used only by the analysis step.
- Workflows use the default `GITHUB_TOKEN` with read-only contents permission; no step echoes secrets.
- Provider keys never enter CI: automated tests use WireMock only.

# Code Summary - u1-walking-skeleton

Plan: `code-generation-plan.md` (approved; Steps 1 to 20 built, Step 21 completed by this summary, `source-manifest.json` and `traceability.json`). Test instructions: `unit-test-instructions.md`.

## Files created

| Area | Paths |
| --- | --- |
| Contracts | `contracts/README.md`, `contracts/openapi/public-search.yaml` (C1 v1 plus gateway 503/504), `contracts/openapi/provider-internal.yaml` (C2 v1) |
| Learning notes | `docs/learning/phase-0-compose-profiles.md`, `phase-0-hexagonal-and-archunit.md`, `phase-0-gateway-correlation-id.md`, `phase-0-opentelemetry-tracing.md`, `phase-0-angular-shell.md` |
| api-gateway | `services/api-gateway/`: Maven Wrapper, `pom.xml`, Dockerfile, README, profiles `local`/`test`/`aws`; `domain/CorrelationId`; `adapters/in/web/` correlation web filter, context and `GatewayProblemHandler`; `config/` properties, CORS and routing, telemetry |
| search-service stub | `services/search-service/`: same template; `domain/` Money (BigDecimal), Segment, Slice, StubOffer, ProviderStatus, SearchStatus, StubSearchResult; `application/` SearchUseCase and ProviderSearchPort; `adapters/in/web/` controller, DTOs, ProblemAdvice, correlation filter; `adapters/out/http/IgnavProviderClient` |
| provider-ignav stub | `providers/provider-ignav/`: same template; `domain/IgnavOfferMapper` and value types; `application/ProviderSearchUseCase`; `adapters/in/web/ProviderSearchController`; `adapters/out/http/IgnavClient` |
| Frontend | `frontend/`: Angular 22 with Material 3, standalone components and signals; shell (skip link, header, footer); `core/` ApiClient, TelemetryService, runtime config; `skeleton-check/` S0 page and components; Dockerfile (nginx 1.30.9-alpine as user `nginx`) with runtime `config.json` from environment variables; Vitest setup; README |
| Local stack | `infra/docker-compose/docker-compose.yml` (core, `apps`, `observability`; 14 containers, memory limits summing to 5,504 MB; ports on 127.0.0.1), `.env.example`, README, Collector, Jaeger, Prometheus and Grafana configuration, WireMock Ignav stand-in; `infra/keycloak/skyroute-realm.json` |
| Scripts | `scripts/verify.sh`, `scripts/measure-search.sh` |
| CI | `.github/workflows/` ci-api-gateway, ci-search-service, ci-provider-ignav, ci-frontend, e2e, secret-scan, image-scan; `.github/dependabot.yml` |

No file the person owned before this work was changed.

## Key implementation decisions

- Correlation ID: the gateway's `CorrelationId` value object keeps a well-formed UUID normalized to lowercase and replaces anything else; the rejected value is never logged or echoed. The ID is echoed on every answer, gateway Problems included.
- Timeouts are total times: adapter to stand-in 2 s, stub to adapter 3 s, gateway to stub 4 s, browser 10 s. Gateway timeout answers `504 /problems/upstream-timeout`, an unreachable stub `503 /problems/service-unavailable`.
- Each service's Problem handler takes precedence over Spring's built-in Problem Details handler so every error carries `correlationId`.
- The browser loads `/config.json` before bootstrap; the frontend container writes it from `API_BASE_URL` and `OTLP_TRACES_URL`. External Google Fonts links were removed so the page makes no third-party calls; the error icon is an inline SVG with a text label.
- CI follows `cicd-pipeline.md`: no trigger-level path filters, a `changes` job, conditional work jobs and an always-running `result` job as the required check.

## Test coverage summary

| Component | Tests | Line coverage | Floors |
| --- | --- | --- | --- |
| api-gateway | 39 of 39 pass | 95.1% overall, 95.2% domain | 70% / 80% met |
| search-service | 25 of 25 pass | 93.7% overall, 84.0% domain | 70% / 80% met |
| provider-ignav | 24 of 24 pass | 95.6% overall, 100% domain | 70% / 80% met |
| frontend | 38 of 38 pass (6 files) | 90.66% lines | none affirmed (informative) |

Spotless, ESLint and Prettier are clean; `ng build` succeeds. Test-first domain steps recorded their Red runs (compile failure, then failing assertions) before Green. JaCoCo thresholds were not changed.

## Tests written but not executed in this stage

- `bash scripts/verify.sh` (the end-to-end check and the verification command): not executed, the Docker daemon is not running on this machine. The Compose stack, health checks, search through the stack, the Jaeger trace and the failure path are therefore unverified.
- `scripts/measure-search.sh`: not executed, same reason.
- Image builds and Trivy scans: not executed, need Docker; they run in CI.
- gitleaks: not installed locally; runs in CI (`secret-scan.yml`).
- axe: runs only in `ci-frontend.yml`.
- The four phase 0 spikes: the learning notes record what each must verify, with the outcome pending the owner's run.

## Deviations from the plan

1. `provider-internal.yaml` gained a `Problem` schema for the C2 400 and 502 answers (additive).
2. `frontend/scripts/test.mjs` wraps the test command so `npm test -- --run` works; frontend coverage scope set in `angular.json` instead of `vitest.config.ts`; `src/testing-library.d.ts` added for matcher types.
3. External font links removed from `index.html` (no third-party calls).
4. nginx base is `nginx:1.30.9-alpine` run as `USER nginx` (the unprivileged image tag does not exist).
5. The Collector image has no shell, so it has no Docker health check; `verify.sh` checks its health extension through the Prometheus container.
6. `infra/docker-compose/jaeger/config.yaml` added: Jaeger v2 needs it for the 10,000-trace cap.
7. `verify.sh` builds and pulls images before the timed start unless `VERIFY_SKIP_PREPARE=1` (set by `e2e.yml`), restarts the adapter after the failure path, and leaves the stack running for inspection at the checkpoint.
8. SonarCloud project keys come from the repository variable `SONAR_ORGANIZATION`.
9. axe fails on any violation, stricter than the designed serious-or-critical threshold.
10. The gateway routes `/api/v1/**` to the search stub; security-design.md describes only `/api/v1/searches`. Internal paths remain unreachable. To confirm at the checkpoint.
11. The Ignav request and response shapes used by the stub adapter and the stand-in are assumed (plan Assumptions); U3 replaces them with the real API's shapes.
12. LocalStack removed from the phase 0 stack (owner decision at the skeleton checkpoint, 2026-12-21): the first `verify.sh` run showed `localstack/localstack:2026.12.0` exits with code 55 without `LOCALSTACK_AUTH_TOKEN`. Nothing uses SNS or SQS before phase 3. It returns in phase 3 with a free LocalStack account token read from the shell environment locally and a repository secret in CI; no older unmaintained image is pinned. The core stack is now PostgreSQL, Redis, Keycloak and Mailpit (AC1.1.1 and BR1.1 read four core containers, not five), and the memory limits sum to 4,736 MB. Changed: `infra/docker-compose/docker-compose.yml`, its README and `.env.example`, `.github/workflows/image-scan.yml`, `docs/learning/phase-0-compose-profiles.md`. To add to the end-of-Inception documentation update (`docs/08`, and the phase 3 Unit that first uses SNS).
13. Configurable host ports (owner request at the skeleton checkpoint, 2026-12-21): the second `verify.sh` run could not publish the gateway on 8080 because a local Apache service (from an EDB PostgreSQL install) held it. The owner stopped that service and a local PostgreSQL 17 service, and asked for `GATEWAY_PORT` (default 8080) and `POSTGRES_PORT` (default 5432). The gateway's published port reads `GATEWAY_PORT`; the frontend's `API_BASE_URL` defaults to `http://localhost:${GATEWAY_PORT}`; `verify.sh` and `measure-search.sh` read the host port Compose actually published (`docker compose port api-gateway 8080`) unless `GATEWAY_URL` is set. PostgreSQL is now published on `127.0.0.1:${POSTGRES_PORT}` for local tools (before, it was not published); services inside the network keep using `postgres:5432`. Documented in `infra/docker-compose/README.md` and `.env.example`. To add to `docs/08` in the end-of-Inception documentation update.
14. `scripts/verify.sh`: the offer count no longer stops the script under `set -e` when the body has no offers (review minor finding). Its health waits now count only the services of the profiles being started (`docker compose config --services`), so containers of the `apps` profile left in `created` state by an earlier failed run no longer fail the core check (found on the third run). Its trace check now queries Jaeger's `/api/v3/traces` (OTLP JSON, filtered by `correlation.id`): Jaeger 2.23 no longer serves the legacy `/api/traces` endpoint, so the fourth run failed only that check although the trace with spans from all three services was in Jaeger.

## Notes for the owner

- When committing from Windows, set the executable bit on the three `mvnw` files and `scripts/*.sh` (`git update-index --chmod=+x`); CI calls them through `bash`, so it works either way.
- Actions are pinned by version tag; pinning by commit SHA is stronger.

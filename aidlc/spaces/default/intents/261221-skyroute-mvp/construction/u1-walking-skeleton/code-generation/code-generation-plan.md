# Code Generation Plan - u1-walking-skeleton

## Summary

- Builds: the phase 0 walking skeleton: Compose stack with core, apps and observability profiles; `api-gateway`, stub `search-service`, stub `provider-ignav` with a WireMock stand-in; Angular shell with the S0 skeleton check page; C1, C2 and C8 contracts; CI workflows; `scripts/verify.sh`; phase 0 learning notes
- Touches: `contracts/`, `services/api-gateway/`, `services/search-service/`, `providers/provider-ignav/`, `frontend/`, `infra/docker-compose/`, `infra/keycloak/`, `scripts/`, `.github/`, `docs/learning/`
- Tests: about 70 tests: JUnit 5, Mockito and AssertJ unit tests, Spring Boot Test integration tests with WireMock, ArchUnit and contract tests in each of the three services (about 15 each), about 25 Vitest and Angular Testing Library component and service tests, plus the end-to-end `scripts/verify.sh` check

## Inputs

Design artifacts of this Unit: `functional-design/` (`functional-spec.md`, `rules.md`, `entities.md`, `frontend-components.md`), `nfr-requirements/`, `nfr-design/` (`performance-design.md`, `security-design.md` and the rest), `infrastructure-design/` (`infrastructure-specification.md`, `monitoring-design.md`, `cicd-pipeline.md`). Inception: `units-generation/unit-of-work.md` (U1), `contract-design/contract-summary.md` (C1, C2, C8), `requirements-analysis/requirements.md`, `user-stories/stories.md` (US1.1 to US1.4), `refined-mockups/` (S0). Conventions: `docs/02-architecture.md` (ports), `docs/09-conventions.md` (layout, hexagonal packages).

## Testing Contract applied

Methodology `custom` (team): failing tests first for domain logic, then the implementation; adapters (web controllers, HTTP clients, gateway filters, configuration) and the frontend are implemented first and then tested before moving on. In this Unit the domain logic is the correlation ID value object (gateway) and the stub result assembly (search-service) and offer mapping (provider-ignav); those steps are test-first. The skeleton has none of the named critical behaviors (seat concurrency, idempotency, outbox, partial results). The test runner is bootstrapped (Step 2) before the first test step. Spikes are not held to this ordering.

## Story-to-step traceability

| Story | Steps |
| --- | --- |
| US1.1 Local stack with one command (F0-1) | 1, 3, 17, 18, 19, 21 |
| US1.2 Backend service template (F0-2) | 2, 4 to 12 |
| US1.3 Skeleton search end to end, correlation ID and trace (F0-3, F0-4, F0-6) | 3, 5 to 16, 18, 21 |
| US1.4 CI per service (F0-5) | 20 |

## Steps

### Step 1: Learning notes and spikes for phase 0 concepts
- [x] Write `docs/learning/phase-0-compose-profiles.md`, `docs/learning/phase-0-hexagonal-and-archunit.md`, `docs/learning/phase-0-gateway-correlation-id.md`, `docs/learning/phase-0-opentelemetry-tracing.md`, `docs/learning/phase-0-angular-shell.md`: each says what the concept is, why SkyRoute uses it, how it is implemented here and how it is tested (project correction on the learning plan)
- [x] Run each spike from the Bolt plan (Compose profiles; gateway routing and correlation filter; OpenTelemetry from browser and service through the Collector to Jaeger; Angular standalone shell with Material 3) as a throwaway experiment on a `spike/phase-0-<concept>` branch, not merged; record its outcome in a "Spike" section of the matching note
- Traces: project rule (learning plan); Bolt plan B1 spikes

### Step 2: Project structure and test runners
- [x] Create `services/api-gateway/`, `services/search-service/`, `providers/provider-ignav/` as Maven projects with the Maven Wrapper (script-only wrapper, no wrapper jar), Java 25, Spring Boot 4 and the matching Spring Cloud release train; packages `com.skyroute.<service>.{domain,application,adapters,config}` (`docs/09`)
- [x] Add to each `pom.xml`: JUnit 5, Mockito, AssertJ, Spring Boot Test, WireMock, ArchUnit, JaCoCo (check: overall line 70%; `domain` package line 80% once it holds a class), Spotless with Palantir Java Format, an OpenAPI validator for contract tests
- [x] Create `frontend/` with the Angular CLI (latest stable, standalone, strict), Angular Material 3, Vitest with Angular Testing Library, ESLint and Prettier
- [x] Run each unit-scoped command from `unit-test-instructions.md` once with no tests and confirm it executes
- Traces: BR1.5, BR4.3, AC1.2.1; Testing Contract runner step

### Step 3: Contracts first
- [x] `contracts/openapi/public-search.yaml`: C1 v1 exactly as in the contract summary, plus the `X-Correlation-Id` header parameter and response header (C8), and on `POST /searches` the gateway answers `503` (`/problems/service-unavailable`) and `504` (`/problems/upstream-timeout`) next to `503 /problems/no-provider-available`
- [x] `contracts/openapi/provider-internal.yaml`: C2 v1 exactly as in the contract summary, with the `X-Correlation-Id` header
- [x] `contracts/README.md`: the shared conventions, the C8 header rules (lowercase UUID, kept as the same value, echoed in every answer and Problem), and the problem type table including the two gateway types
- Traces: project rule (contract first); C1, C2, C8; infrastructure-specification.md gateway error answers

### Step 4: Service template configuration (all three services)
- [x] `application.yml` with profiles `local`, `test`, `aws` (empty placeholder); Actuator health and Prometheus endpoints on a management port; structured JSON logging (ECS) to stdout; Micrometer tracing with the OpenTelemetry bridge, always-on sampler in `local`, OTLP export to the Collector URL from configuration with a 2 s export timeout
- [x] A request filter in each service that puts `correlationId` (from `X-Correlation-Id`) into the logging context and the `correlation.id` span attribute, cleared after the request
- [x] Typed, validated configuration properties so a missing value stops start-up naming the property
- [x] Dockerfile per service: pinned `eclipse-temurin` 25 JRE base, non-root user, `-Xmx384m`
- Traces: BR1.3, BR1.6, BR2.4, BR2.5, NFR11.8, NFR11.9, NFR13.8, NFR10.2

### Step 5: Gateway domain, test first
- [x] Red: `CorrelationIdTest` (domain): valid lowercase kept; valid uppercase normalized to lowercase; absent creates a new UUID v4; wrong length, non-hex, control characters and over-36-character values replaced; rejected input never exposed by `toString`
- [x] Green: `domain/CorrelationId` value object with no Spring dependency
- Traces: BR2.2, NFR11.1, security-design.md correlation ID table

### Step 6: Gateway routing, filters and errors (implement, then test)
- [x] Route `POST /api/v1/searches` and `/api/v1/**` to the search stub; no route for `/internal/**`; route response timeout 4 s, connect timeout 1 s
- [x] Global correlation filter (runs first): applies `CorrelationId`, forwards it downstream, echoes it on every response
- [x] CORS from configuration: frontend origin only, methods `GET`, `POST`, `OPTIONS`, allowed headers `Content-Type`, `X-Correlation-Id`, `traceparent`, `tracestate`, exposed `X-Correlation-Id`, no credentials, max age 10 minutes, applied to error answers too
- [x] Error handler: route timeout gives `504 /problems/upstream-timeout`, connection failure gives `503 /problems/service-unavailable`, both `application/problem+json` with `correlationId` and the CORS and correlation headers
- [x] Tests: correlation filter (missing, valid, uppercase, malformed, echoed on errors), CORS (allowed origin preflight, foreign origin gets no allow headers, exposed header), routing (no internal route), timeout with WireMock delay 4.5 s gives 504, stopped downstream gives 503, `traceparent` invalid starts a new trace
- Traces: BR2.2, BR2.3, BR3.5, NFR9.4 to NFR9.8, NFR11.2, NFR13.6, AC1.3.x

### Step 7: Search stub domain, test first
- [x] Red: `StubSearchResultTest` (domain): two provider offers give status `COMPLETE`, one `IGNAV` provider status `OK` with the offer count and latency; money kept as `BigDecimal` with its currency; offer IDs keep the `stub_` prefix
- [x] Green: `domain/StubSearchResult`, `domain/StubOffer`, `domain/Money` (BigDecimal), `domain/ProviderStatus`
- Traces: BR3.3, entities.md (StubSearchResult, StubOffer, Money, ProviderStatus), project rule (no floating-point money)

### Step 8: Search stub application and adapters (implement, then test)
- [x] `application/SearchUseCase` with port `ProviderSearchPort`; `adapters/in/web/SearchController` for `POST /api/v1/searches` validating the C1 request (`400 /problems/validation`); `adapters/out/http/IgnavProviderClient` calling `POST /internal/v1/offers/search` with a 3 s overall request timeout (1 s connect inside), forwarding `X-Correlation-Id` and trace context
- [x] Adapter failure, error or timeout gives `503 /problems/no-provider-available` with `correlationId`; the span of the failed hop is marked as an error
- [x] Tests: controller (valid request 200 in the C1 shape, invalid 400), client with WireMock standing in for the adapter (200 mapping, 502 gives 503, 3.5 s delay gives 503 within the budget, connection refused gives 503), correlation ID forwarded, C1 contract test of the response against `contracts/openapi/public-search.yaml`, ArchUnit hexagonal rules
- Traces: BR3.3, BR3.4, BR2.3, NFR16.2, NFR13.5, AC1.3.x

### Step 9: Adapter domain, test first
- [x] Red: `IgnavOfferMapperTest` (domain): an Ignav-shaped offer maps to a C2 `ProviderOffer` with `REDIRECT`, price as decimal string and currency, one slice; `providerOfferId` gets the `stub_` prefix; a missing price is rejected
- [x] Green: `domain/IgnavOfferMapper` and its value types, no Spring dependency
- Traces: C2, entities.md StubOffer

### Step 10: Adapter application and adapters (implement, then test)
- [x] `adapters/in/web/ProviderSearchController` for `POST /internal/v1/offers/search` (C2); `adapters/out/http/IgnavClient` calling the WireMock stand-in with a 2 s overall request timeout; API key header name and base URL from configuration, no key required in phase 0
- [x] Stand-in failure or timeout gives `502 /problems/provider-error`; `realCall` is `false` for the stand-in
- [x] Tests: controller, client with WireMock (200, 500 gives 502, 2.5 s delay gives 502), starts with no key set, C2 contract test against `contracts/openapi/provider-internal.yaml`, ArchUnit rules
- Traces: C2, NFR9.3, NFR16.2, BR3.3

### Step 11: Service READMEs
- [x] `services/api-gateway/README.md`, `services/search-service/README.md`, `providers/provider-ignav/README.md`: how to start, configure (every environment variable by name) and test
- Traces: BR1.4, NFR13, project rule (README per service)

### Step 12: Frontend shell (implement, then test)
- [x] `AppShell`, `SkipLink`, `AppHeader` (brand only, no booking or sign-in entries), `AppFooter` with "Demo project. Test data only. No real tickets or payments.", light and dark theme following the system setting, Material 3 theme, `data-testid` on interactive elements
- [x] Tests: footer text, header has no "My bookings" or "Sign in", skip link is first focusable and moves focus to main, theme follows the media query
- Traces: BR3.6, BR3.7, NFR14.1, frontend-components.md

### Step 13: Frontend services (implement, then test)
- [x] `ApiClient`: new lowercase UUID v4 per call in `X-Correlation-Id`; reads the echoed ID; maps any non-200 Problem answer and network error to an error carrying the correlation ID; aborts at 10 s
- [x] `TelemetryService`: OpenTelemetry web SDK with fetch instrumentation, propagation only to the gateway origin, always-on sampler, OTLP HTTP export to the Collector URL from the environment file, bounded queue of 512 spans, export errors swallowed (debug log only), no URL query or body capture
- [x] Tests: new ID per call, ID read from the response, 503 and 504 Problems and a network error each mapped with the ID, 10 s abort, `traceparent` only to the gateway origin, export failure does not throw
- Traces: BR2.1, BR2.5, BR2.6, NFR13.7, NFR11.3, NFR15.1

### Step 14: Skeleton check page S0 (implement, then test)
- [x] `SkeletonCheckPage` with the S0 states Idle, Searching, Results, Failed (signals); `SearchButton` disabled while Searching; `StatusRegion` polite for progress and results, assertive for the error; `StubOfferList` and `StubOfferItem` with "STUB", route and price formatted from the decimal string
- [x] Sends the fixed stub search (BOG to MAD, today plus 30 days, 1 adult, ECONOMY, USD)
- [x] Tests: idle to searching to results with "2 stub offers received." and "Correlation ID: <id>"; failed with "The search service did not answer. Correlation ID: <id>." for 503, 504 and network error; a new press clears the previous result; button disabled while searching; error has text and an icon with a label
- Traces: BR3.1, BR3.2, BR3.4, functional-spec.md S0 state machine, AC1.3.x, AC1.4.x

### Step 15: Frontend container
- [x] `frontend/Dockerfile`: production build served by a pinned `nginx` stable image as a non-root user; gateway and Collector URLs injected at container start from environment variables into a runtime config file
- [x] `frontend/README.md`: start, configure, test
- Traces: NFR10.2, BR1.4

### Step 16: WireMock Ignav stand-in
- [x] `infra/docker-compose/wiremock/ignav/mappings/` and `__files/`: one search mapping returning two Ignav-shaped offers for any request; no key check
- Traces: team Walking Skeleton practice, NFR9.3, NFR17.1

### Step 17: Docker Compose stack
- [x] `infra/docker-compose/docker-compose.yml`: core (PostgreSQL, Redis, Keycloak in dev mode importing `infra/keycloak/skyroute-realm.json` with an empty `skyroute` realm, LocalStack with SNS and SQS, Mailpit), `apps` (WireMock stand-in, gateway, search stub, provider-ignav, frontend), `observability` (Collector, Jaeger, Prometheus, Grafana); every image pinned; one `skyroute` network; host ports bound to 127.0.0.1 as in `infrastructure-specification.md`; memory limits per `scalability-design.md`; health checks and `depends_on: service_healthy`; `restart: unless-stopped`
- [x] `infra/docker-compose/otel-collector/config.yaml` (OTLP HTTP receiver with CORS for the frontend origin and 1 MB max body, batch 1 s or 512 spans, OTLP exporter to Jaeger); Jaeger in-memory with max 10,000 traces; `prometheus/prometheus.yml` scraping the three services every 15 s with 2-hour retention; `grafana/provisioning/` with the data source and the "Walking skeleton" dashboard
- [x] `infra/docker-compose/.env.example` with variable names and local defaults only (frontend origin, Grafana and Keycloak local admin passwords); `infra/docker-compose/README.md`
- Traces: BR1.1, BR1.2, BR1.3, NFR13.1 to NFR13.4, NFR16.4, NFR11.4 to NFR11.10, NFR9.4, security-design.md network exposure

### Step 18: Verification script
- [x] `scripts/verify.sh` (POSIX bash, runs from the repository root, on Git Bash and Linux): memory-limit check (every service has a limit, sum under 8,192 MB); start `core` and time health against 180 s; start `apps` and `observability` and time health against 5 minutes; happy-path search with a known lowercase correlation ID (200, two offers, echoed ID, any 5xx fails); Jaeger lookup by `correlation.id` every 2 s for at most 30 s with spans from gateway, stub and adapter; failure path with the adapter stopped (expects `503 /problems/no-provider-available` with the ID); print container memory use; non-zero exit on any failure; name unhealthy containers
- [x] `scripts/measure-search.sh`: 100 sequential searches after one warm-up, prints p50 and p95 (local only)
- Traces: verification command (Delivery Planning), NFR13.1, NFR13.2, NFR13.4, NFR16.1, NFR16.4, NFR11.5, cicd-pipeline.md end-to-end workflow

### Step 19: Repository hygiene
- [x] `.github/dependabot.yml` for Maven (three projects), npm, Docker and GitHub Actions, weekly
- [x] `.gitleaks.toml` only if the default rules need an allow-list entry for `.env.example` (local defaults); otherwise none
- Traces: NFR9.1, NFR10.1

### Step 20: CI workflows
- [x] `.github/workflows/ci-api-gateway.yml`, `ci-search-service.yml`, `ci-provider-ignav.yml`, `ci-frontend.yml`, `e2e.yml`, `secret-scan.yml`, `image-scan.yml` exactly as `cicd-pipeline.md` describes: no trigger-level path filter; a `changes` job; conditional work jobs; an always-running `result` job per workflow; read-only `GITHUB_TOKEN`; SonarCloud step only when `SONAR_TOKEN` exists; Trivy on built images failing on critical findings with a fix; axe on the built frontend; `e2e.yml` builds images, pulls third-party images, runs `scripts/verify.sh`, uploads Compose logs, tears down, 20-minute timeout
- [x] Path sets use the real layout: the adapter lives in `providers/provider-ignav/`
- Traces: BR4.1 to BR4.4, NFR9.2, NFR10.1, NFR12.1, NFR12.2, NFR14.1, AC1.4.x (US1.4)

### Step 21: Run, summarize, trace
- [x] Run every unit-scoped test command; run `bash scripts/verify.sh` when Docker is running (otherwise record it as not executed with the reason)
- [ ] Write `code-summary.md`, `source-manifest.json` and `traceability.json` (Step 5 of the stage)

## Assumptions

- The WireMock stand-in returns an Ignav-shaped JSON designed for the skeleton (`docs/03-providers.md` does not give Ignav's response shape); U3 replaces it with recorded real responses. Added in Step 16; Step 9 maps that shape.
- `infra/keycloak/skyroute-realm.json` holds an empty `skyroute` realm so Keycloak starts healthy now; U11 and U12 add clients and roles. Added in Step 17.
- `scripts/measure-search.sh` is a local helper for NFR16.1, not run in CI. Added in Step 18.
- The adapter lives in `providers/provider-ignav/` (`docs/09` layout); earlier design files wrote `services/provider-ignav`. Applied in Steps 2, 10, 11 and 20.
- Spikes run on throwaway `spike/...` branches and are not merged; only the learning notes keep their outcome. Step 1.

No data-model element (table, column or persisted entity) is added: the skeleton stores nothing.

## Testing Contract

```json
{
  "version": 1,
  "methodology": "custom",
  "source": "team",
  "ordering": "We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.",
  "scope": "mvp",
  "test_strategy": "standard",
  "project_type": "greenfield",
  "applicable_notes": [
    {
      "layer": "org",
      "text": "We treat tests as a first-class deliverable in every Bolt. The specific\nmethodology (TDD, BDD, ATDD, or classic test-after) is affirmed at\npractices-discovery and recorded in `team.md` under this heading with explicit\n`Methodology` and `Ordering` fields; Code Generation resolves those fields\nindependently from coverage, tooling, and scope notes.\n\nWhen no posture has been affirmed, our default per scope is:\n- **Methodology**: test-after\n- **Ordering**: implement each applicable testable layer, then write and run\n  that layer's tests.\n- `mvp`, `enterprise`, `feature`, `infra` add an 80% line-coverage\n  floor and CI execution before merge.\n- `bugfix`, `security-patch` add a targeted regression for the specific\n  bug/vulnerability and require the existing suite to remain green.\n- `express` uses the Minimal strategy: requirement-driven unit tests (one per\n  requirement, with a happy-path floor per component); existing tests remain\n  green.\n- `poc`, `refactor`, `workshop`, `classic` add no extra new-test floor and require the\n  existing suite to remain green.\n\nThe active `Test Strategy` still applies in every scope and determines test\nvolume/types. Scope floors are additive; they never reduce or replace the\nselected strategy.\n\nBuild and Test verifies defined coverage floors and affirmed quality targets;\nthey may not be weakened to make a step pass.\n\nAffirm a stricter posture in `team.md` if the team commits to one."
    },
    {
      "layer": "team",
      "text": "- **Methodology**: custom\n- **Methodology evidence**: Interview Q3 chose a mixed cadence: test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results), test-after for adapters and the frontend. No single methodology value covers both, so the value is `custom`.\n- **Ordering**: We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.\n- Tests are a first-class deliverable of every story; the definition of done requires tests passing. A phase's spikes come before production code and are not held to this ordering.\n- Coverage floors, measured with JaCoCo and enforced in CI: at least 80% line coverage of each service's domain layer, and at least 70% line coverage of each service as a whole.\n- Domain logic: unit tests with JUnit 5, Mockito and AssertJ.\n- Persistence, messaging and concurrency: integration tests with Spring Boot Test and Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.\n- External providers: WireMock stubs. Automated tests never call real provider APIs.\n- Contracts: adapters and the public API are validated against the OpenAPI and JSON Schema files in `contracts/`.\n- The seat-hold concurrency test (50 threads against the same seat, exactly one winner) is mandatory for `skyroute-air`.\n- Idempotency: API tests reuse the same `Idempotency-Key` and prove that retries never create duplicates.\n- Security: per-service tests prove that booking endpoints require a valid JWT and that users can only access their own bookings.\n- Architecture: ArchUnit tests enforce the hexagonal dependency rules in every backend service.\n- Frontend: component and service tests with Vitest and Angular Testing Library; accessibility checked with axe in CI.\n- End to end: Playwright grows with each phase (search in phase 1, comparison in phase 2, booking in phase 3) and runs through `e2e.yml` against the Compose stack on pull requests to `main`.\n- Load: k6 against the p95 targets in `docs/06-non-functional-requirements.md`: search in phase 2 with one provider failing, seat hold in phase 3.\n- Static analysis: SonarCloud in CI, with no blocking issues.\n- CI runs every test level above before merge; a failing check blocks the pull request. Coverage floors and quality targets are never lowered to make a step pass."
    },
    {
      "layer": "project",
      "text": "- Domain logic: unit tests with JUnit 5, Mockito and AssertJ; at least 80% coverage of the domain layer.\n- Persistence, messaging and concurrency: integration tests with Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.\n- External providers: WireMock stubs. Automated tests never call real provider APIs.\n- The seat-hold concurrency test (50 threads, exactly one winner) is mandatory for `skyroute-air`.\n- Critical user flows are covered by Playwright end-to-end tests."
    }
  ],
  "obligations": {
    "strategy": "standard",
    "strategy_volume": [
      "Five to eight tests per component.",
      "Unit tests plus integration tests for key boundaries.",
      "Add E2E, performance, or security tests when requirements demand them."
    ],
    "scope_floor": [
      "Meet an 80% line-coverage floor.",
      "Run the selected tests in CI before merge."
    ],
    "combination_rule": "Apply every selected-strategy obligation and every scope-floor obligation; neither replaces the other, and a targeted scope regression may add the narrowest necessary test type beyond the strategy default."
  },
  "plan_profile": {
    "methodology": "custom",
    "runner_step": "Bootstrap the minimal test runner/configuration and record the exact unit-scoped command.",
    "runner_ready_before_first_test": true,
    "testable_layers": [
      "Data model / database behavior",
      "Repository / data access",
      "Business logic",
      "API / endpoint",
      "Frontend behavior"
    ],
    "steps": [
      "Project structure and production configuration skeleton.",
      "Bootstrap the minimal test runner/configuration and record the exact unit-scoped command.",
      "Custom ordering - We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.",
      "Implementation and tests - preserve that exact ordering; do not convert it to layer-local TDD.",
      "Environment/build configuration.",
      "Documentation and traceability."
    ]
  },
  "input_sha256": "sha256:d42635ab69b5f530c535bccd697f32a85f169a0ad5a9768e7c9b3d47951ee9ae",
  "contract_sha256": "sha256:c0d8b6755803d3181a88a6670477dc1431308d393b39d3a796379d852defb2b0"
}
```

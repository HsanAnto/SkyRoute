# Infrastructure Specification - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-design/` (performance-design.md, security-design.md, scalability-design.md, reliability-design.md, observability-design.md, logical-components.md), `inception/domain-design/components.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `infrastructure-design-questions.md`, `docs/02-architecture.md` (ports), `docs/08-infrastructure.md`.

## Deployment

| Facet | Choice | Rationale |
| --- | --- | --- |
| Compute model | Containers on Docker Compose, one instance each | Team Deployment practice: local only in this intent; stateless services (NFR16.3, NFR16.5) |
| Location | `infra/docker-compose/docker-compose.yml` with profiles `core` (default, no profile flag), `apps`, `observability` | BR1.1, BR1.2; one command per profile |
| Networking | One bridge network `skyroute`; services reach each other by name; host ports published on 127.0.0.1 only | security-design.md network exposure |
| Ingress | Browser to frontend (4200), gateway (8080) and Collector browser receiver (4318); developer UIs: Jaeger 16686, Prometheus 9090, Grafana 3000, Keycloak 8180, Mailpit 8025 | Only the gateway and Collector take browser traffic; UIs are developer tools on loopback |
| Not published | search-service stub (8081), provider-ignav (8091), WireMock Ignav stand-in, PostgreSQL 5432, Redis 6379, LocalStack 4566, Collector gRPC and metrics ports | Internal services reachable only through the gateway (C2) |
| Egress | None needed: WireMock replaces Ignav | NFR17.1 zero spend; no real provider calls in tests |
| Storage | No volumes for skeleton services; PostgreSQL uses a named volume for later phases; Jaeger in memory | Nothing to persist in phase 0 |
| Environments | `local` profile only (also used in CI); `test` profile for Testcontainers tests | Team Code Style profiles; `aws` profile arrives in phase 5 |
| IaC approach | Compose file and Dockerfiles in the repository; no cloud IaC in this intent | Team Deployment practice; Terraform belongs to phase 5 |
| Sizing | Per-container memory limits from scalability-design.md, 5,504 MB total, under the 8,192 MB ceiling checked by `scripts/verify.sh` | NFR16.4 |
| Images | Service images built from pinned base images (`eclipse-temurin` 25 JRE, `nginx` stable for the frontend), non-root user; third-party images pinned by version tag | NFR10.2 |

## Timeouts (total time, connect included)

| Caller to callee | Timeout | Answer on expiry | Tested in |
| --- | --- | --- | --- |
| provider-ignav to WireMock | 2 s | `502 /problems/provider-error` | Adapter integration test, WireMock delay 2.5 s |
| search-service stub to provider-ignav | 3 s | `503 /problems/no-provider-available` | Stub integration test, WireMock standing in for the adapter, delay 3.5 s |
| api-gateway to search-service stub | 4 s | `504 /problems/upstream-timeout` | Gateway test, WireMock standing in for the stub, delay 4.5 s |
| api-gateway, stub unreachable | connect failure | `503 /problems/service-unavailable` | Gateway test with no stub listening |
| Browser to api-gateway | 10 s | S0 error state | Frontend test with a never-answering stub |

Each limit is a total time, so the inner one always expires first (2 < 3 < 4 < 10 s). This replaces the separate connect and read values in performance-design.md.

Enforcement: the gateway uses its route response timeout (4 s) and a connect timeout of 1 s, which is inside the 4 s; the stub and the adapter wrap each outbound call in an overall request timeout (3 s and 2 s) that covers connect and read together, with a shorter connect timeout (1 s) inside it; the browser uses an abort signal at 10 s.

## Gateway error answers

A gateway error handler turns routing failures into Problem Details. Both new types are owned by the gateway (C8) and are listed for the documentation update of `docs/04`.

| Type | Status | When | Headers |
| --- | --- | --- | --- |
| `/problems/upstream-timeout` | 504 | The routed service did not answer within the route timeout | `X-Correlation-Id`, CORS headers for the frontend origin |
| `/problems/service-unavailable` | 503 | The routed service cannot be reached | Same |

The correlation filter runs before routing, so the normalized ID exists when the error handler builds the answer; the CORS configuration applies to error answers as well.

Contract and S0 alignment:
- Contract first (project rule): before the gateway code is written, the C8 gateway contract in `contracts/` gains both types and the `504` and `503` answers on `POST /api/v1/searches`; the contract summary's problem table and `docs/04-api-contracts.md` are updated in the end-of-Inception documentation pass together with the lowercase correlation ID change to C8.
- S0: the functional spec's Failed transition names "503 or network error". It is read as "any non-200 answer, network error or the 10 s abort", as reliability-design.md already states, so `504 /problems/upstream-timeout` and `503 /problems/service-unavailable` both move S0 to Failed with the same error text and the echoed correlation ID. The frontend test covers both statuses.

## Infrastructure Services

| Service | Role | Configuration | Notes |
| --- | --- | --- | --- |
| PostgreSQL | database | One server, version pinned, 512 MB limit, named volume | Core profile; unused by skeleton services; per-service databases are created by later Units |
| Redis | cache | Version pinned, 128 MB limit, no persistence | Core profile; first used by search-service in phase 1 |
| Keycloak | identity provider | Dev mode with an imported empty `skyroute` realm, 768 MB limit, start period 120 s | Core profile; unused until phase 3 |
| LocalStack | queue and topic emulation | SNS and SQS only, 768 MB limit | Core profile; unused until phase 3 |
| Mailpit | mail catcher | 64 MB limit | Core profile; unused until phase 3 |
| WireMock Ignav stand-in | provider double | Mappings in `infra/docker-compose/wiremock/ignav/`, 256 MB limit | Apps profile; no key needed (NFR9.3) |
| OpenTelemetry Collector | span pipeline | OTLP HTTP receiver for the browser (CORS, 1 MB max body) and for services; batch processor; OTLP exporter to Jaeger's OTLP endpoint; 256 MB limit | Observability profile |
| Jaeger | trace store and UI | All-in-one, memory storage, max 10,000 traces, 512 MB limit | Observability profile |
| Prometheus | metrics | Scrapes gateway, stub and adapter management endpoints every 15 s, 2-hour retention, 384 MB limit | Observability profile |
| Grafana | dashboards | Provisioned data source and "Walking skeleton" dashboard from files, anonymous viewer off, 256 MB limit | Observability profile |
| Load balancer, CDN, DNS | - | Not used | Single local instance per service |

## Start order and health

| Container | Health check | Depends on (healthy) |
| --- | --- | --- |
| Java services | Spring Boot health endpoint every 5 s, start period 60 s | gateway on stub; stub on provider-ignav; provider-ignav on WireMock |
| Frontend | Static server answers `/` | gateway |
| Infrastructure | Native readiness command (database ready, Redis ping, Keycloak and LocalStack health URLs) | none |
| Collector, Jaeger | Health extension or UI port | Collector on Jaeger |

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
| --- | --- | --- | --- |
| Compose file and profiles | U1 | Every later Unit adds its services | Each Unit edits only its own service blocks and adds memory limits; the 8,192 MB check applies to all |
| `skyroute` network | U1 | All | Service names are the only addresses |
| Observability stack (Collector, Jaeger, Prometheus, Grafana) | U1 | All | Each service exports to the Collector and exposes its own metrics endpoint |
| PostgreSQL server | U1 (container) | Later Units, one database each | A service connects only to its own database with its own user (project rule) |
| Keycloak realm | U1 (empty realm) | U11, U12 | Clients and roles added by the Units that need them |

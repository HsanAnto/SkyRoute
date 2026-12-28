# 02 - Architecture

## Principles

1. **One service, one responsibility, one database.** No service reads another service's database.
2. **Contract first.** Every API is defined in OpenAPI and every event in JSON Schema before it is implemented (`contracts/` directory).
3. **Fail partially, not completely.** If a provider is down, search returns whatever is available.
4. **Asynchronous where no immediate answer is needed** (notifications, alerts); synchronous where the user is waiting (search, seat hold).
5. **Hexagonal architecture inside each service:** a framework-free domain, with adapters for HTTP, persistence and messaging.

## System context (C4 level 1)

```mermaid
flowchart TB
  V([Traveler]) -->|searches, compares, books| SR[SkyRoute]
  SR -->|real fares| IG[Ignav API]
  SR -->|Google Flights fares| SP[SerpApi]
  SR -->|test offers and orders| DU[Duffel API - test mode]
  SR -->|emails| EM[Email service]
  SR -->|identity| ID[Keycloak / Amazon Cognito]
```

## Containers (C4 level 2)

```mermaid
flowchart LR
  subgraph client [Client]
    FE[frontend<br/>Angular SPA]
  end

  subgraph edge [Edge]
    GW[api-gateway<br/>Spring Cloud Gateway]
    IDP[Keycloak / Cognito]
  end

  subgraph search [Search]
    SS[search-service]
    RC[(Redis<br/>cache and quotas)]
  end

  subgraph providers [Providers]
    IG[provider-ignav]
    SP[provider-serpapi]
    DU[provider-duffel]
    SA[skyroute-air]
    SADB[(PostgreSQL<br/>skyroute_air)]
  end

  subgraph bookings [Bookings]
    BS[booking-service]
    BSDB[(PostgreSQL<br/>booking)]
    PS[payment-service]
    PSDB[(PostgreSQL<br/>payment)]
  end

  subgraph async [Asynchronous]
    BUS[[SNS topics + SQS queues]]
    NS[notification-service]
    PA[price-alert-service]
    PADB[(PostgreSQL<br/>alerts)]
  end

  FE --> GW
  GW -. validates JWT .-> IDP
  GW --> SS
  GW --> BS
  GW --> PA
  SS --> RC
  SS --> IG
  SS --> SP
  SS --> DU
  SS --> SA
  SA --> SADB
  BS --> BSDB
  BS --> SA
  BS --> DU
  BS --> PS
  PS --> PSDB
  BS -- booking.* --> BUS
  PS -- payment.* --> BUS
  PA -- price.dropped --> BUS
  BUS --> NS
  BUS --> BS
  PA --> SS
  PA --> PADB
```

The diagram shows the target system. In the MVP (phases 0 to 3), `notification-service`, `price-alert-service` and `provider-duffel` do not exist yet, `booking-service` calls `payment-service` synchronously and decides from its answer (payment events start in phase 4), and the booking events go to one SNS topic with no queue or consumer.

## Services

| Service | Responsibility | Owned data | Local port | From phase |
| --- | --- | --- | --- | --- |
| `frontend` | Angular SPA: search, results, seat map, checkout, my bookings, alerts | - | 4200 | 0 |
| `api-gateway` | Single entry point, routing, JWT validation, CORS, rate limiting, correlation ID | - | 8080 | 0 |
| `search-service` | Orchestrates search: parallel provider calls, normalization, de-duplication, ranking, caching and quota control | Redis | 8081 | 0 (stub), 1 |
| `booking-service` | Booking lifecycle and saga orchestration (seat, payment, confirmation) | PostgreSQL `booking` | 8082 | 3 |
| `payment-service` | Simulated, idempotent payments with test cards that approve or decline | PostgreSQL `payment` | 8083 | 3 |
| `notification-service` | Consumes events and sends emails (Mailpit locally, SES on AWS) | - | 8084 | 4 |
| `price-alert-service` | Price alerts: stores watched routes, re-runs searches periodically and publishes `price.dropped` | PostgreSQL `alerts` | 8085 | 4 |
| `provider-ignav` | Ignav adapter (real fares and booking links) | - | 8091 | 0 (stub), 1 |
| `provider-serpapi` | SerpApi Google Flights adapter (real fares) | - | 8092 | 2 |
| `provider-duffel` | Duffel adapter in test mode (offers and orders) | - | 8093 | 4 |
| `skyroute-air` | Simulated airline: routes, flights, seat inventory, holds and ticketing | PostgreSQL `skyroute_air` | 8094 | 2 |

Of the services, only `frontend` and `api-gateway` publish a port on the host (bound to `127.0.0.1`); the other services are reached on the Compose network. Their local ports are the ports they listen on inside it.

Local supporting infrastructure: PostgreSQL 5432, Redis 6379, Keycloak 8180, Mailpit 8025, OpenTelemetry Collector 4318 (OTLP over HTTP), Prometheus 9090, Grafana 3000, Jaeger 16686, and LocalStack 4566 from phase 3. The gateway and PostgreSQL host ports are configurable (`GATEWAY_PORT`, `POSTGRES_PORT`), see [Infrastructure](08-infrastructure.md).

## Communication

| Type | Where | Technology |
| --- | --- | --- |
| Synchronous | Frontend to gateway to services; search to providers; booking to skyroute-air and payment | REST/JSON over HTTP, `RestClient` with Resilience4j |
| Asynchronous | Booking, payment and price events | SNS (publish) and SQS (one queue per consumer); transactional outbox for reliable publishing |

### Timeouts and resilience rules

Every timeout is a total time, connection included, and each inner limit fires before the outer one. The limits for Ignav come from real calls (2026-12-22): 3.1 to 3.6 s for one way, 7.5 to 7.6 s for a round trip, and up to 3.3 s for a booking link. A service that stops gives its running requests 14 s to end, and Compose waits 20 s before it kills the container.

| Call | Timeout | Retries | Circuit breaker |
| --- | --- | --- | --- |
| browser to gateway | 15 s | 0 | No |
| gateway to `search-service` | 13.5 s | 0 | No |
| gateway to each other service | 4 s | 0 | No |
| search (whole fan-out) | 13.1 s for the answer; 7.3 s for a booking link | - | - |
| search to each provider | Ignav: 12.3 s for a search, 6.3 s for a booking link. SerpApi and SkyRoute Air: 4 s for a search. SkyRoute Air: 4 s for the live details of an offer | 1 for a search, 200 ms after a failure (no connection, connection lost before the whole answer arrived, or HTTP 5xx) within the first 2 s, inside the same budget; never when a connected provider does not answer in time, and none for links and live details | Yes, per provider: opens when half of the last 10 calls failed, for 30 s, then one trial call |
| adapter to its external provider (or WireMock) | Ignav: 12 s for a search, 6 s for a booking link | 0 | No |
| booking to skyroute-air | 2 s | 0 (operations use the booking ID as idempotency key), except ticketing: up to 2 retries after 1 s and 2 s, within the 30 s payment grace | Yes |
| booking to payment | 3 s | 1, with the same idempotency key | Yes |

The search has its retry and its circuit breakers since phase 2 (F2-3): the circuit breaker and the time limit are those of Resilience4j, the retry is code of `search-service`, because each attempt reserves its own call. The booking calls get theirs in phase 3.

When the gateway cannot get an answer from a service it answers with Problem Details itself: `504 /problems/upstream-timeout` when the service did not answer within the route timeout, `503 /problems/service-unavailable` when it could not be reached.

## Data

- **One database per service** on a single PostgreSQL instance (local and RDS), with separate schemas and users. Migrations with Flyway, added with the first service that has a database (`skyroute-air`, phase 2). Migrations are forward-only and stay compatible with the previous version (expand, then contract).
- **Redis** for per-provider search cache, the booking links of its offers, provider quota counters (Ignav lifetime total, SerpApi monthly, daily cap per real provider) and gateway rate limiting. `search-service` checks the counters before calling a provider ([ADR 0007](adr/0007-provider-quotas-in-search-service.md)).
- **Exchange rates:** fixed USD, EUR and COP rates in one configuration file (`infra/config/exchange-rates.yaml`, schema in `contracts/config/`), mounted read-only into `search-service` and `booking-service`, which convert prices. Amounts are decimal values, never floating point.
- **Airports:** the OurAirports open dataset, loaded by `search-service` at startup (license to be verified during integration); if that is trimmed, a static list of the 15 SkyRoute Air airports plus the 50 busiest airports in the Americas and Europe.

## Security

- OAuth 2.0 / OIDC: the frontend obtains tokens from the identity provider (Authorization Code with PKCE); the gateway validates the JWT and propagates the user to downstream services in `X-User-Id` (the JWT `sub` claim). Any `X-User-Id` sent by the browser is removed by the gateway.
- Search, airports, offers and seat maps are public; bookings, payments and alerts require authentication. A traveler only reaches their own bookings; another user's booking answers `404`.
- The seat map is the one public route into `skyroute-air` (read-only); every other `skyroute-air` operation is internal ([ADR 0009](adr/0009-public-seat-map-route.md)).
- CORS allows only the frontend origin, at the gateway and at the OpenTelemetry Collector (browser spans).
- Provider API keys live only in environment variables (local) and AWS Secrets Manager (cloud). Never in the repository.
- Internal service-to-service traffic stays inside the private network (Docker network or VPC).

## Observability

- `X-Correlation-Id` is set at the gateway and propagated to every service and event. A missing value gets a new UUID; a valid UUID in any case is kept as the same value, normalized to lowercase; anything else is replaced by a new UUID and never logged or echoed. The lowercase value is forwarded, logged, traced (`correlation.id` span attribute) and echoed in every response, including Problem Details.
- Distributed tracing with OpenTelemetry: the services and the browser (fetch instrumentation) send spans over OTLP to the **OpenTelemetry Collector**, which forwards them to Jaeger locally (in memory, at most 10,000 traces, 100% sampling) and to X-Ray on AWS. One request from the browser is one trace ([ADR 0010](adr/0010-tracing-through-collector.md)). The text typed in an airport field and offer IDs are left out of the spans of the browser and the gateway, and of the error lines in the log of the gateway.
- Metrics with Micrometer: latency per provider, error rate, cache hit ratio, remaining quota, bookings by status.
- Structured JSON logs (ECS format), each line with the correlation ID; no passenger names, emails, birth dates or card numbers in logs, traces or events.

## Decisions

See the [Architecture Decision Records](adr/).

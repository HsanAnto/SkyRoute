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

## Services

| Service | Responsibility | Owned data | Local port |
| --- | --- | --- | --- |
| `frontend` | Angular SPA: search, results, seat map, checkout, my bookings, alerts | - | 4200 |
| `api-gateway` | Single entry point, routing, JWT validation, CORS, rate limiting, correlation ID | - | 8080 |
| `search-service` | Orchestrates search: parallel provider calls, normalization, de-duplication, ranking, caching and quota control | Redis | 8081 |
| `booking-service` | Booking lifecycle and saga orchestration (seat, payment, confirmation) | PostgreSQL `booking` | 8082 |
| `payment-service` | Simulated, idempotent payments with test cards that approve or decline | PostgreSQL `payment` | 8083 |
| `notification-service` | Consumes events and sends emails (Mailpit locally, SES on AWS) | - | 8084 |
| `price-alert-service` | Price alerts: stores watched routes, re-runs searches periodically and publishes `price.dropped` | PostgreSQL `alerts` | 8085 |
| `provider-ignav` | Ignav adapter (real fares and booking links) | - | 8091 |
| `provider-serpapi` | SerpApi Google Flights adapter (real fares) | - | 8092 |
| `provider-duffel` | Duffel adapter in test mode (offers and orders) | - | 8093 |
| `skyroute-air` | Simulated airline: routes, flights, seat inventory, holds and ticketing | PostgreSQL `skyroute_air` | 8094 |

Local supporting infrastructure: PostgreSQL 5432, Redis 6379, Keycloak 8180, LocalStack 4566, Mailpit 8025, Prometheus 9090, Grafana 3000, Jaeger 16686.

## Communication

| Type | Where | Technology |
| --- | --- | --- |
| Synchronous | Frontend to gateway to services; search to providers; booking to skyroute-air and payment | REST/JSON over HTTP, `RestClient` with Resilience4j |
| Asynchronous | Booking, payment and price events | SNS (publish) and SQS (one queue per consumer); transactional outbox for reliable publishing |

### Resilience rules (Resilience4j)

| Call | Timeout | Retries | Circuit breaker |
| --- | --- | --- | --- |
| search to each provider | 3 s | 1 (network errors only) | Yes, per provider |
| booking to skyroute-air | 2 s | 0 (operations use an idempotency key) | Yes |
| booking to payment | 3 s | 1, with the same idempotency key | Yes |

## Data

- **One database per service** on a single PostgreSQL instance (local and RDS), with separate schemas and users. Migrations with Flyway.
- **Redis** for per-provider search cache, per-provider quota counters and gateway rate limiting.
- **Airports:** the OurAirports open dataset, loaded by `search-service` at startup (license to be verified during integration).

## Security

- OAuth 2.0 / OIDC: the frontend obtains tokens from the identity provider (Authorization Code with PKCE); the gateway validates the JWT and propagates the user to downstream services.
- Search is public; bookings, payments and alerts require authentication.
- Provider API keys live only in environment variables (local) and AWS Secrets Manager (cloud). Never in the repository.
- Internal service-to-service traffic stays inside the private network (Docker network or VPC).

## Observability

- `X-Correlation-Id` is generated at the gateway and propagated to every service and event.
- Distributed tracing with OpenTelemetry (Jaeger locally, X-Ray on AWS).
- Metrics with Micrometer: latency per provider, error rate, cache hit ratio, remaining quota, bookings by status.
- Structured JSON logs.

## Decisions

See the [Architecture Decision Records](adr/).

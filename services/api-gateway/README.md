# api-gateway

Single entry point of the SkyRoute public API. Spring Cloud Gateway (WebFlux) on Java 25 and Spring Boot 4.

It:

- routes `/api/v1/airports`, `/api/v1/searches` and `/api/v1/offers/**` to `search-service`. Any other path answers
  `404`; each new service adds its own paths, and no route reaches `/internal/**`;
- normalizes `X-Correlation-Id` (a well-formed UUID is kept and lowercased, anything else is replaced by a new
  lowercase UUID v4), forwards it downstream, echoes it on every answer, adds it to logs (`correlationId`) and to
  the server span (`correlation.id`);
- answers CORS for the frontend origin only (no credentials, `X-Correlation-Id` exposed);
- turns routing failures into RFC 9457 Problem Details with `X-Correlation-Id` and CORS headers:
  `504 /problems/upstream-timeout` when `search-service` does not answer within 13.5 s, and
  `503 /problems/service-unavailable` when it cannot be reached or no connection to it is free within 500 ms;
- never writes an offer ID to a span or a problem answer: `/api/v1/offers/{offerId}` is shown instead, also for its
  booking link;
- leaves the text typed in an airport field out of its spans and its log: spans show `/api/v1/airports` without the
  query, and a failed route is logged without the address;
- removes any `X-User-Id` sent by a client;
- exports traces over OTLP HTTP and exposes Prometheus metrics on the management port. Metrics are not pushed to the
  Collector, which takes only traces.

Contract: `contracts/openapi/public-search.yaml` (C1, C8).

## Ports

| Port | Use |
| --- | --- |
| 8080 | API (published on 127.0.0.1 in Compose) |
| 9080 | Management: `/actuator/health`, `/actuator/prometheus` (not published) |

## Start

With the whole stack (recommended), from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

On its own, from this folder (needs `search-service` on `http://localhost:8081`):

```bash
./mvnw spring-boot:run
```

The default profile is `local`.

## Configure

| Environment variable | Meaning | `local` default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `SEARCH_SERVICE_URL` | Base URL of `search-service` | `http://localhost:8081` |
| `SEARCH_SERVICE_TIMEOUT_MS` | Total time for an answer of `search-service`; over 1000 | `13500` |
| `FRONTEND_ORIGIN` | The only origin allowed by CORS; a wildcard is refused at start | `http://localhost:4200` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Fixed in `application.yml`: a 1 s connect timeout, 4 s for any later route without a limit of its own, CORS max age 10
minutes, and a pool of 50 connections to `search-service` where a request waits at most 500 ms for a free one. Logs are
ECS JSON on standard output. No secret is needed.

## Test

```bash
./mvnw test      # unit, integration (WireMock stands in for search-service), contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply   # format with Palantir Java Format
```

The integration tests start the gateway on a random port and never need Docker.

# search-service

Flight search of SkyRoute. Spring Boot 4 (Web MVC) on Java 25.

In phase 0 it is a stub (walking skeleton): `POST /api/v1/searches` validates the C1 request, calls
`provider-ignav` once over C2 and answers the offers in the C1 shape with status `COMPLETE`. There is no cache,
no fan-out and no persistence yet; phase 1 (story F1-1) replaces the stub with the real search.

- Every offer ID starts with `stub_`; money amounts are decimal strings.
- An invalid request answers `400 /problems/validation` with the failing fields.
- When `provider-ignav` fails, answers badly or does not answer within 3 s, the answer is
  `503 /problems/no-provider-available` (inside the gateway's 4 s budget).
- `X-Correlation-Id` is read (or created), echoed, logged as `correlationId`, added to spans as `correlation.id`
  and forwarded to `provider-ignav` together with the W3C trace context.

Contracts: `contracts/openapi/public-search.yaml` (C1, served) and `contracts/openapi/provider-internal.yaml`
(C2, called).

## Ports

| Port | Use |
| --- | --- |
| 8081 | API (not published in Compose; reached through `api-gateway`) |
| 9081 | Management: `/actuator/health`, `/actuator/prometheus` |

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

On its own, from this folder (needs `provider-ignav` on `http://localhost:8091`):

```bash
./mvnw spring-boot:run
```

## Configure

| Environment variable | Meaning | `local` default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `PROVIDER_IGNAV_URL` | Base URL of `provider-ignav` | `http://localhost:8091` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Fixed in `application.yml`: 3 s total time per call to `provider-ignav`, connect included, with a 1 s connect
timeout inside it. Logs are ECS JSON on standard output. No secret is needed in phase 0.

## Test

```bash
./mvnw test      # domain unit tests, integration tests (WireMock stands in for provider-ignav), contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply
```

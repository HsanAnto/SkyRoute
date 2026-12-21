# provider-ignav

Adapter between SkyRoute and the Ignav flight search API. Spring Boot 4 (Web MVC) on Java 25.

It serves the internal provider contract C2 (`POST /internal/v1/offers/search`) and translates each Ignav
itinerary into a C2 `ProviderOffer`: booking type `REDIRECT`, price as a decimal string with its currency, one
slice built from the legs.

In phase 0 (walking skeleton) it talks only to a WireMock stand-in of Ignav
(`infra/docker-compose/wiremock/ignav/`), needs no API key, prefixes every offer ID with `stub_` and answers
`realCall: false`. Phase 1 (story F1-3) connects the real API.

- When Ignav fails, answers badly or does not answer within 2 s, the answer is `502 /problems/provider-error`
  (inside search-service's 3 s budget).
- An invalid request answers `400 /problems/validation`.
- `X-Correlation-Id` is read (or created), echoed, logged as `correlationId` and added to spans as `correlation.id`.
- Automated tests never call the real Ignav API; they use WireMock.

Contract: `contracts/openapi/provider-internal.yaml` (C2).

## Ports

| Port | Use |
| --- | --- |
| 8091 | C2 API (not published in Compose; reached only by `search-service`) |
| 9091 | Management: `/actuator/health`, `/actuator/prometheus` |

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

On its own, from this folder (needs an Ignav stand-in on `http://localhost:8099`):

```bash
./mvnw spring-boot:run
```

## Configure

| Environment variable | Meaning | `local` default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `IGNAV_BASE_URL` | Base URL of Ignav (the WireMock stand-in in phase 0) | `http://localhost:8099` |
| `IGNAV_SEARCH_PATH` | Path of the Ignav search operation | `/v1/flights/search` |
| `IGNAV_API_KEY_HEADER` | Name of the header carrying the key | `X-Api-Key` |
| `IGNAV_API_KEY` | The Ignav API key. Empty in phase 0; the header is sent only when a key is set. Never commit it | empty |
| `IGNAV_REAL_API` | `true` only when `IGNAV_BASE_URL` points to the real API; drives `realCall` in C2 answers | `false` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Fixed in `application.yml`: 2 s total time per call to Ignav, connect included, with a 1 s connect timeout
inside it. Logs are ECS JSON on standard output; the API key is never logged.

## Test

```bash
./mvnw test      # domain unit tests, WireMock client and controller tests, contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply
```

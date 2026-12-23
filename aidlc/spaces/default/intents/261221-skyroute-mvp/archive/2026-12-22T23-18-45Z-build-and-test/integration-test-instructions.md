# Integration Test Instructions - phase 0 (u1-walking-skeleton)

Strategy: Standard. Key boundaries of the walking skeleton: browser to gateway, gateway to `search-service`, `search-service` to `provider-ignav`, `provider-ignav` to its WireMock Ignav stand-in, and every service to the OpenTelemetry Collector and Jaeger.

## In-process boundary tests (run by each `mvnw verify`)

| Boundary | Test | Stand-in |
| --- | --- | --- |
| Gateway to `search-service` (routing, CORS, correlation ID, 504 and 503 Problem answers) | `GatewayRoutingIntegrationTest`, `GatewayUnreachableIntegrationTest` | WireMock |
| `search-service` to `provider-ignav` (3 s budget, 503 `no-provider-available`) | `IgnavProviderClientTest` and the controller tests | WireMock |
| `provider-ignav` to Ignav (2 s budget, mapping to the common model) | client and controller tests | WireMock |
| Public and internal contracts | `OpenApiContractTest` in each service | `contracts/openapi/*.yaml` |

No phase 0 test needs a database or cache container. Testcontainers joins with the first service that has one.

## Whole-stack test

`bash scripts/verify.sh` (needs Docker running). It:

1. Checks that every container has a memory limit and that the limits sum under 8,192 MB.
2. Builds the images (not timed), starts the core profile and waits for health (budget 180 s), then the `apps` and `observability` profiles (budget 300 s), naming any container that is not healthy in time.
3. Sends the stub search through the gateway and expects `200` with two `stub_` offers and the correlation ID echoed.
4. Finds the trace in Jaeger by `correlation.id` through the `/api/v3` API, with spans from `api-gateway`, `search-service` and `provider-ignav`.
5. Stops `provider-ignav`, expects `503 /problems/no-provider-available` with the correlation ID, and starts it again.
6. Prints container memory use.

`VERIFY_SKIP_PREPARE=1` skips the image build on a warm machine. For a cold start, first run `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability down`.

## Latency

`bash scripts/measure-search.sh` sends 100 sequential stub searches through the gateway on the warm stack (first call excluded) and prints p50 and p95. Target: p95 under 1 s. Local only, not in CI.

## Test data

The fixed stub search BOG to MAD (one adult, ECONOMY, USD); WireMock mappings under `infra/docker-compose/wiremock/`. No real provider is ever called.

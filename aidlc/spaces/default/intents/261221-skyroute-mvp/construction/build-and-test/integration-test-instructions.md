# Integration Test Instructions - phase 1 (U1 to U4)

Strategy: Standard. Boundaries of phase 1: browser to gateway, gateway to `search-service`, `search-service` to Redis and to `provider-ignav`, `provider-ignav` to Ignav (always its WireMock stand-in in tests), and every service to the OpenTelemetry Collector.

Unit tests and their commands are in `unit-test-instructions.md` of each Unit; the choices behind them are in its `code-generation-plan.md` and the results in its `code-summary.md`.

## Boundary tests inside each build

Run by each `mvnw verify` and by `npm --prefix frontend run test:coverage`.

| Boundary | Tests | Stand-in |
| --- | --- | --- |
| Gateway to `search-service` | `GatewayRoutingIntegrationTest`, `GatewaySearchRoutesIntegrationTest`, `GatewayUnreachableIntegrationTest`, `MetricsExportTest` | WireMock |
| `search-service` to Redis | `RedisClientTest`, `RedisQuotaAdapterTest`, `RedisStoredResultsAdapterTest`, `RedisBookingLinksAdapterTest` | Real Redis (Testcontainers) |
| `search-service` to `provider-ignav` | `IgnavProviderClientTest`, `BookingLinkIntegrationTest`, `WholeServiceTest` | WireMock, real Redis |
| `provider-ignav` to Ignav | `IgnavClientTest`, `StandInAnswersTest` | WireMock, with the same answers as Compose, checked against Ignav's published specification |
| Contracts | `OpenApiContractTest` in each service; example answers of the frontend tests | `contracts/openapi/*.yaml` |
| Frontend to the API | `api-client.spec.ts` and the page services | Angular's HTTP test client, in jsdom |

## Whole stack

`bash scripts/verify.sh`, with Docker running. It checks that real calls are off, the chain of time limits, the memory limits, start-up within budget, airport suggestions, a search, its trace, the stored answer, offer details, booking links, a Redis restart and a stopped adapter. `VERIFY_SKIP_PREPARE=1` skips the image build.

On GitHub, `e2e.yml` runs the same script on an empty machine, which is the cold start. For a cold start locally, first run `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability down`. It removes the containers and with them the traces in Jaeger; the volumes stay.

## Browser tests

With the stack running:

- `npm --prefix frontend run e2e:check-start`: the tests refuse to start when real calls are on.
- `npm --prefix frontend run e2e`: Chromium and Firefox, axe, 320 px, and two measurements that run alone at the end.

## Speed and load

`bash scripts/measure-search.sh`, with the stack running and nothing else using it. It deletes stored results, so never run it together with the browser tests. Local only, not in CI; k6 arrives in phase 2 (U7).

## Containers and packages

- `docker build -t skyroute/frontend:check frontend`, then `bash frontend/scripts/check-container.sh skyroute/frontend:check`.
- Trivy on each image: `docker run --rm -v //var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.77.0 image --scanners vuln --severity CRITICAL,HIGH --ignore-unfixed skyroute/<image>:local`.

## Expected coverage

At least 70% of the lines of each service and of the frontend, 80% of each `domain` package and of the frontend's search rules, address and formats, and 80% of the whole project.

## By hand, at each phase review

| Check | How |
| --- | --- |
| Screen reader | NVDA on the search and results pages: each announcement in "Accessibility" of U4's `functional-spec.md` is heard once |
| Zoom | 200% in the browser: neither page scrolls sideways |
| Grayscale | Windows color filter: errors, notices and disabled buttons still read as words |

## Test data

BOG to MAD (two offers), BOG to GRU (200 offers) and BOG to EZE (none), one adult, ECONOMY, USD. Answers of the stand-in are in `infra/docker-compose/wiremock/ignav/`. No test calls Ignav or opens its site.

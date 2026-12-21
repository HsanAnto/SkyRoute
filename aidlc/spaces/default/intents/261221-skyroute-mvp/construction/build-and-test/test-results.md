# Test Results - phase 0 (u1-walking-skeleton)

Run on 2026-12-21 on the owner's Windows 11 machine (16 GB), Docker Desktop engine 29.10, Temurin 25, Node 26. Single Build and Test pass for the phase 0 close; Units 2 to 12 are not built yet.

## Build

| Command | Exit | Result |
| --- | --- | --- |
| `services/api-gateway: bash ./mvnw -B spotless:check verify` | 0 | BUILD SUCCESS, all coverage checks met |
| `services/search-service: bash ./mvnw -B spotless:check verify` | 0 | BUILD SUCCESS, all coverage checks met |
| `providers/provider-ignav: bash ./mvnw -B spotless:check verify` | 0 | BUILD SUCCESS, all coverage checks met |
| `npm --prefix frontend run lint` | 0 | All files pass linting |
| `npm --prefix frontend run format:check` | 0 | All matched files use Prettier code style |
| `npm --prefix frontend run build` | 0 | Bundle written to `frontend/dist/skyroute-frontend` |

## Tests

| Suite | Total | Passed | Failed | Skipped |
| --- | --- | --- | --- | --- |
| api-gateway (unit, integration, architecture, contract) | 39 | 39 | 0 | 0 |
| search-service | 25 | 25 | 0 | 0 |
| provider-ignav | 24 | 24 | 0 | 0 |
| frontend (Vitest, jsdom; 6 files) | 38 | 38 | 0 | 0 |
| **Total** | **126** | **126** | **0** | **0** |

The per-unit commands 1 to 4 of `unit-test-instructions.md` are the `test` phase of commands 5 to 7 and the frontend run, so each distinct command ran once. The api-gateway output contains `Failed to export spans` errors: the tests point the OTLP exporter at an unused port on purpose, and no test failed.

## Coverage (JaCoCo line coverage, from `target/site/jacoco/jacoco.csv`)

| Service | Whole service | Domain package | Floors (service 70%, domain 80%) |
| --- | --- | --- | --- |
| api-gateway | 155/163 = 95.1% | 20/21 = 95.2% | Met |
| search-service | 284/304 = 93.4% | 63/76 = 82.9% | Met |
| provider-ignav | 238/249 = 95.6% | 50/50 = 100% | Met |
| All Java services together | 677/716 = 94.6% | 133/147 = 90.5% | mvp floor 80%: Met |
| frontend (`npm run test:coverage`, v8) | lines 204/225 = 90.7% (statements 92.1%, branches 87.8%) | - | no affirmed floor; above 80% |

## Whole stack: cold start (`bash scripts/verify.sh`)

Before each run the stack was stopped with `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability down` (containers and network removed; image cache kept, the image build is not timed). Two cold runs, both exit 0:

| Check | Run 1 | Run 2 | Budget |
| --- | --- | --- | --- |
| Memory limits sum | 4,736 MB | 4,736 MB | under 8,192 MB |
| Core healthy (PostgreSQL, Redis, Keycloak, Mailpit) | not captured (output cut) | 21 s | 180 s |
| `apps` and `observability` healthy | 28 s | 28 s | 300 s |
| Stub search through the gateway | 200, two `stub_` offers, ID echoed | same | - |
| Trace in Jaeger by `correlation.id` | found after 4 s | found after 4 s | 30 s |
| Adapter stopped | 503 `/problems/no-provider-available`, ID echoed | same | - |
| Whole script, wall clock | 67 s | 66 s | - |

Run 2 correlation ID: `1a0e46b6-15d7-4217-8702-488603333d26`.

## Latency (`bash scripts/measure-search.sh`, warm stack)

100 calls, 0 non-200 answers, p50 20 ms, p95 24 ms (target p95 under 1 s).

## Other checks

| Check | Command | Result |
| --- | --- | --- |
| Image scan | `docker run --rm -v //var/run/docker.sock:/var/run/docker.sock aquasec/trivy:0.77.0 image --scanners vuln --severity CRITICAL,HIGH --ignore-unfixed skyroute/<image>:local` | 0 CRITICAL in all four images. HIGH with a fix: 2 each in the three Java images (Ubuntu 24.04 packages), 9 in the frontend image (Alpine 3.24 packages) |
| Missing configuration stops start-up | `docker run --rm -e SPRING_PROFILES_ACTIVE=local -e PROVIDER_IGNAV_URL= skyroute/search-service:local` | Exit 1, `APPLICATION FAILED TO START`, names `skyroute.search.ignav.baseUrl` |
| No secret or build output staged | `git ls-files -c -o --exclude-standard` filtered for `.env`, keys, `target/`, `node_modules/`, `dist/`, `coverage/` | Only `infra/docker-compose/.env.example` (placeholders); `infra/docker-compose/.env` is ignored |
| Accessibility (axe) | `npx @axe-core/cli@4.14.1 http://127.0.0.1:4200/ --exit` | Not run: needs a ChromeDriver this machine does not have. Runs in `ci-frontend.yml` on GitHub with the runner's Chrome |

## Target Verification Matrix

See `build-and-test-summary.md`, which holds the finalized matrix.

## Failures

None. No loop-back was needed.

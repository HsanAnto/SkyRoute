# Unit Test Instructions - u1-walking-skeleton

Strategy: Standard (5 to 8 tests per component, unit tests plus integration tests for key boundaries), mvp scope floor, team Testing Contract (`custom`: domain logic test-first; adapters and frontend implemented, then tested).

## Framework setup

| Area | Tools | Configuration |
| --- | --- | --- |
| Java services | JUnit 5, Mockito, AssertJ, Spring Boot Test, WireMock (in-process), ArchUnit, JaCoCo, an OpenAPI validator | `pom.xml` of each service (Step 2 of the plan) |
| Frontend | Vitest with Angular Testing Library, jsdom | `frontend/vitest.config.ts` (Step 2) |
| End to end | `scripts/verify.sh` against the Compose stack | needs Docker running |

No test in this Unit needs a database or cache container: the skeleton services use none. Testcontainers is added to the template dependencies for later Units.

## How to run this Unit's tests

Run each command from the repository root. Each is scoped to this Unit's code only.

1. Gateway tests:
   `services/api-gateway/mvnw -f services/api-gateway/pom.xml test`
2. Search stub tests:
   `services/search-service/mvnw -f services/search-service/pom.xml test`
3. Ignav adapter tests:
   `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml test`
4. Frontend tests:
   `npm --prefix frontend run test -- --run`

Each command is runnable as soon as Step 2 of the plan is done, before the first test-first step.

Coverage threshold commands (kept separate, see below):

5. `services/api-gateway/mvnw -f services/api-gateway/pom.xml verify`
6. `services/search-service/mvnw -f services/search-service/pom.xml verify`
7. `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml verify`

End-to-end check (needs Docker running):

8. `bash scripts/verify.sh`

## Expected coverage targets

- Per backend service, JaCoCo line coverage: at least 70% of the service and at least 80% of the `domain` package (team floors; the 80% domain floor applies once `domain` holds a class, which it does in all three services in this Unit). These thresholds are enforced by `verify` (commands 5 to 7); a run that fails only on a threshold with every test passing is recorded as such, not as a failed test. Build and Test checks the floors on the full suite.
- The mvp scope floor (80% line coverage) is checked by Build and Test on the assembled project.
- Frontend: coverage is reported, with no affirmed floor (cicd-pipeline.md).

## Expected tests per component

| Component | Kind | About |
| --- | --- | --- |
| Gateway `CorrelationId` | unit, test-first | 7 |
| Gateway filter, CORS, routing, errors | integration with WireMock | 8 |
| Gateway ArchUnit | architecture | 2 |
| Search stub domain | unit, test-first | 6 |
| Search stub controller, client, contract | integration with WireMock | 8 |
| Search stub ArchUnit | architecture | 2 |
| Adapter mapper | unit, test-first | 5 |
| Adapter controller, client, contract | integration with WireMock | 7 |
| Adapter ArchUnit | architecture | 2 |
| Frontend shell | component | 5 |
| Frontend `ApiClient`, `TelemetryService` | service | 8 |
| Frontend S0 page | component | 8 |

## Mocking and stubbing

- Downstream HTTP is always WireMock: the gateway's tests stand WireMock in for the search stub, the stub's tests stand it in for the adapter, the adapter's tests stand it in for Ignav. No test calls a real provider (project rule).
- Timeouts are tested with WireMock fixed delays just above each budget (4.5 s, 3.5 s, 2.5 s).
- Mockito only for ports inside a service; never for HTTP.
- Frontend: `HttpTestingController` for the API; the OpenTelemetry exporter is replaced by an in-memory exporter.

## Test data

- The fixed stub search: BOG to MAD, departure today plus 30 days (computed with an injectable clock), 1 adult, ECONOMY, USD.
- Two stub offers with `stub_` IDs and prices as decimal strings; kept as JSON files under each service's `src/test/resources/`.
- Correlation IDs: fixed UUIDs in lowercase and uppercase plus malformed samples (`not-a-uuid`, a 37-character value, a value with a line break).

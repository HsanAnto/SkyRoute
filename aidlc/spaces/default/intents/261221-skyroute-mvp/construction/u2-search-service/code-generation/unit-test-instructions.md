# Unit Test Instructions - u2-search-service

Strategy: Standard (5 to 8 tests per component, plus integration tests at key boundaries), with the mvp floor and the team's `custom` Testing Contract: domain, partial results and quota test-first; adapters and gateway tested right after they are written.

## Framework setup

| Area | Tools | Needs |
| --- | --- | --- |
| Domain and use cases | JUnit 5, Mockito, AssertJ | Nothing |
| Redis adapters and whole service | Spring Boot Test, Testcontainers with the Redis image of the Compose file | Docker running |
| Provider client and gateway | WireMock in the test process | Nothing |
| Contracts | The OpenAPI and JSON Schema test helper of phase 0 | Nothing |
| Architecture | ArchUnit | Nothing |

The runner exists since phase 0, so every command below can run before the first new test is written.

## How to run this Unit's tests

From the repository root. Commands 1 and 2 do not depend on each other and can run at the same time.

1. Search service, all of it, because this Unit owns the whole module:
   `services/search-service/mvnw -f services/search-service/pom.xml test`
2. The gateway classes this Unit changes:
   `services/api-gateway/mvnw -f services/api-gateway/pom.xml test -Dtest='Gateway*Test,OpenApiContractTest,HexagonalArchitectureTest'`

While working on one area, without Docker:

3. `services/search-service/mvnw -f services/search-service/pom.xml test -Dtest='com.skyroute.search.domain.**,com.skyroute.search.application.**'`

Coverage and formatting, kept separate:

4. `services/search-service/mvnw -f services/search-service/pom.xml spotless:check verify`
5. `services/api-gateway/mvnw -f services/api-gateway/pom.xml spotless:check verify`

On the real stack, with Docker running:

6. `bash scripts/verify.sh`
7. `bash scripts/measure-search.sh`

## Expected coverage targets

- At least 80% of the lines of `domain` and 70% of the service, checked by commands 4 and 5.
- The mvp floor of 80% is a project-wide floor; Build and Test checks it on the full suite.
- A run that fails only on a coverage limit, with every test passing, is recorded as that and not as a failed test. No limit is lowered.

## Expected tests per component

| Component | Kind | About |
| --- | --- | --- |
| Request rules and search key | unit, test-first | 20 |
| Offers, prices, limits, offer ID, order, status | unit, test-first | 32 |
| Airport matching | unit, test-first | 8 |
| Search, offer details and airports use cases | unit, test-first | 25 |
| Quota counters | integration with Redis, test-first | 11 |
| Stored results and Redis client | integration with Redis | 8 |
| Provider client | integration with WireMock | 13 |
| Reference data and settings | unit and start-up | 8 |
| Web layer and C1 contract | integration | 12 |
| Logs, metrics, traces | integration | 5 |
| Whole service and architecture | integration | 8 |
| Gateway changes | integration with WireMock | 5 |

## Mocking and stubbing

- The adapter is always WireMock. No test calls a real provider, and the `test` profile has no default adapter address, so a test that forgets the stub fails.
- Redis is always a real container. A slow Redis is made by pausing it, a lost connection by closing it from the server side.
- Fakes or Mockito only for the ports of the use cases.
- Time comes from a fixed or movable clock. The only real waits are the 3 s limit, the expiry test with a short duration, and one 60 s Redis outage.

## Test data

- BOG to MAD, 30 days ahead, 1 adult, ECONOMY, USD, as in phase 0; variations change one field at a time.
- Provider answers as JSON files in `src/test/resources/adapter/`.
- Rates in tests: 1 USD = 0.90 EUR = 4000 COP.
- Each test uses its own provider hash or clears Redis first, so tests can run in any order.

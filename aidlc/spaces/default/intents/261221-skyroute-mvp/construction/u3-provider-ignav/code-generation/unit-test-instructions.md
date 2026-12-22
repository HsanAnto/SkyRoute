# Unit Test Instructions - u3-provider-ignav

Strategy: Standard (5 to 8 tests per component, plus integration tests at key boundaries), with the mvp floor and the team's `custom` Testing Contract: domain rules, use cases, one call for many presses and settling are test-first; adapters, web, settings and the gateway are tested right after they are written.

## Framework setup

| Area | Tools | Needs |
| --- | --- | --- |
| Domain and use cases | JUnit 5, Mockito, AssertJ | Nothing |
| Client for Ignav, client for the adapter, gateway | WireMock in the test process | Nothing |
| Claims, links, quota and whole `search-service` | Spring Boot Test, Testcontainers with the Redis image of the Compose file | Docker running |
| Contracts | The OpenAPI test helper of each service, and a trimmed copy of Ignav's specification in the adapter | Nothing |
| Architecture | ArchUnit | Nothing |

The runners exist since phase 0, so every command below can run before the first new test is written.

## How to run this Unit's tests

From the repository root. Commands 1, 2 and 3 do not depend on each other and can run at the same time.

1. The adapter, all of it, because this Unit owns the whole module:
   `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml test`
2. The `search-service` classes this Unit adds or changes:
   `services/search-service/mvnw -f services/search-service/pom.xml test -Dtest='PressOutcomeTest,RequestBookingLinkTest,SearchFlightsTest,GetOfferTest,OfferTest,OfferScreeningTest,Redis*Test,IgnavProviderClientTest,OfferControllerIntegrationTest,SearchControllerIntegrationTest,TelemetryIntegrationTest,OpenApiContractTest,HexagonalArchitectureTest,StartUpTest,WholeServiceTest'`
3. The gateway classes this Unit changes:
   `services/api-gateway/mvnw -f services/api-gateway/pom.xml test -Dtest='Gateway*Test,OpenApiContractTest'`

While working on one area, without Docker:

4. `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml test -Dtest='com.skyroute.ignav.domain.**,com.skyroute.ignav.application.**'`
5. `services/search-service/mvnw -f services/search-service/pom.xml test -Dtest='com.skyroute.search.domain.**,com.skyroute.search.application.**'`

Coverage and formatting, kept separate:

6. `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml spotless:check verify`
7. `services/search-service/mvnw -f services/search-service/pom.xml spotless:check verify`
8. `services/api-gateway/mvnw -f services/api-gateway/pom.xml spotless:check verify`

The scripts, the first without Docker and the others with the real stack:

9. `bash scripts/test-require-stand-in.sh`
10. `bash scripts/verify.sh`
11. `bash scripts/measure-search.sh`

## Expected coverage targets

- At least 80% of the lines of `domain` and 70% of each service, checked by commands 6, 7 and 8.
- The mvp floor of 80% is a project-wide floor; Build and Test checks it on the full suite.
- A run that fails only on a coverage limit, with every test passing, is recorded as that and not as a failed test. No limit is lowered.

## Expected tests per component

| Component | Kind | About |
| --- | --- | --- |
| Call mode and key | unit, test-first | 14 |
| Country, mapping, fingerprint, limit of 200 | unit, test-first | 28 |
| Link choice and link check | unit, test-first | 16 |
| Adapter use cases | unit, test-first | 12 |
| Client for Ignav | integration with WireMock | 20 |
| Adapter web, settings, start, architecture | integration | 14 |
| Adapter logs, metrics, traces | integration | 6 |
| Press outcome and press use case | unit, test-first | 26 |
| Changes to search and offer details | unit, test-first | 5 |
| Claims and links | integration with Redis, test-first | 9 |
| Stored searches | integration with Redis | 4 |
| Client for the adapter | integration with WireMock | 8 |
| `search-service` web, measurements, whole service | integration | 10 |
| Gateway | integration with WireMock | 3 |

## Mocking and stubbing

- **No test calls Ignav.** The `test` profile refuses real mode. The real address is tested as a value only.
- Tests that need the behavior of real calls build the client directly, marked as real, with the address of a WireMock stub and an invented key.
- The adapter's normal answers are the files of `infra/docker-compose/wiremock/ignav/`, the same ones Compose uses. Errors, delays and broken bodies are added by each test in code.
- In `search-service` the adapter is always WireMock and Redis is always a real container.
- Fakes or Mockito only for the ports of the use cases.

## Time

- Tests of time limits give the client short limits. One test for each default checks the real one.
- A slow body, a silent server and a connection that is never accepted are separate cases.
- Time comes from a fixed or movable clock everywhere else.

## Test data

- BOG to MAD, 30 days ahead, 1 adult, ECONOMY, USD, as in phase 0; variations change one field at a time.
- Tokens, prices and links are invented. Links use `example.com`.
- The key in tests is a marker text, so that a search for it in logs, spans, metrics and answers proves that it never appears.
- Each test uses its own offers or clears `search:*` first, so tests can run in any order.

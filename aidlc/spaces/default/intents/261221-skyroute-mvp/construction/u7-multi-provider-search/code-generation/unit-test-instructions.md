# Unit Test Instructions - u7-multi-provider-search

Strategy: Standard (5 to 8 tests per component, plus integration tests at key boundaries), with the mvp floor and the team's `custom` Testing Contract: domain rules, use cases, circuit, retry and allowance are test-first; the HTTP client, Redis, web, settings, measurements and gateway filters are tested right after they are written.

## Framework setup

| Area | Tools | Needs |
| --- | --- | --- |
| Domain and use cases | JUnit 5, Mockito, AssertJ | Nothing |
| Circuit | JUnit 5 with the real Resilience4j and a controlled clock | Nothing |
| Client for the sites, gateway | WireMock in the test process | Nothing |
| Quota, stored results and whole `search-service` | Spring Boot Test, Testcontainers with the Redis image of the Compose file | Docker running |
| Contracts and stand-in files | The OpenAPI test helper of each service | Nothing |
| Architecture | ArchUnit | Nothing |
| Load script | Bash with a replaced `docker` | Nothing |
| Load test | k6 in a container | Docker running, ports of the stack free |

The runners exist since phase 0, so commands 1 to 5 can run before the first new test is written.

## How to run this Unit's tests

From the repository root. Commands 1, 2 and 3 do not depend on each other and can run at the same time.

1. The `search-service` classes this Unit adds or changes:
   `services/search-service/mvnw -f services/search-service/pom.xml test -Dtest='ProviderProfileTest,OfferGroupingTest,BestScoreTest,SearchTagsTest,SearchStatusTest,SearchSummaryTest,OfferScreeningTest,OfferIdTest,OfferTest,SiteCircuitTest,AskSiteTest,SearchFlightsTest,GetOfferTest,RequestBookingLinkTest,ProviderClientTest,Redis*Test,QuotaGaugesTest,TelemetryIntegrationTest,*ControllerIntegrationTest,BookingLinkIntegrationTest,OpenApiContractTest,StandInFilesTest,HexagonalArchitectureTest,StartUpTest,TimeLimitsTest,WholeServiceTest' -Dsurefire.failIfNoSpecifiedTests=false`
2. The gateway classes this Unit adds or changes:
   `services/api-gateway/mvnw -f services/api-gateway/pom.xml test -Dtest='SearchSummaryTest,SearchTime*Test,Gateway*Test,MetricsExportTest,OpenApiContractTest,HexagonalArchitectureTest' -Dsurefire.failIfNoSpecifiedTests=false`
3. The one class of the Ignav adapter that changes:
   `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml test -Dtest='StandInAnswersTest'`

While working on one area, without Docker:

4. `services/search-service/mvnw -f services/search-service/pom.xml test -Dtest='com.skyroute.search.domain.**,com.skyroute.search.application.**'`
5. `services/api-gateway/mvnw -f services/api-gateway/pom.xml test -Dtest='com.skyroute.gateway.domain.**'`

Coverage and formatting, kept separate:

6. `services/search-service/mvnw -f services/search-service/pom.xml spotless:check verify`
7. `services/api-gateway/mvnw -f services/api-gateway/pom.xml spotless:check verify`
8. `providers/provider-ignav/mvnw -f providers/provider-ignav/pom.xml spotless:check verify`

The scripts. The first two need no Docker. The others use the real stack, one after the other:

9. `bash scripts/test-require-stand-in.sh`
10. `bash scripts/test-load-test.sh`
11. `bash scripts/verify.sh`
12. `bash scripts/measure-search.sh`
13. `bash scripts/load-test.sh complete`

Command 13 takes about 15 minutes plus the build. It refuses to start while the normal stack runs, and never stops that stack itself. `bash scripts/load-test.sh short` is the version of the pull requests, about 2.5 minutes.

## Expected coverage targets

- At least 80% of the lines of `domain` and 70% of each service, checked by commands 6, 7 and 8.
- The mvp floor of 80% is a project-wide floor; Build and Test checks it on the full suite.
- A run that fails only on a coverage limit, with every test passing, is recorded as that and not as a failed test. No limit is lowered.

## Expected tests per component

| Component | Kind | About |
| --- | --- | --- |
| Calls already used | unit, test-first, and integration with Redis | 11 |
| Grouping, score, tags | unit, test-first | 26 |
| Status, summary, screening, offer ID | unit, test-first | 16 |
| Circuit | unit with the real library, test-first | 11 |
| The part of one site | unit, test-first | 32 |
| Search, offer details, link | unit, test-first | 18 |
| Client for the sites | integration with WireMock | 18 |
| Stored results | integration with Redis | 3 |
| Settings, start, architecture | integration | 10 |
| Web and contracts of `search-service`, stand-in files | integration | 13 |
| Measurements of `search-service` | integration | 7 |
| Whole `search-service` | integration with Redis and WireMock | 7 |
| Gateway: meaning of the header | unit, test-first | 5 |
| Gateway: filters and measurement | integration with WireMock | 13 |

About 60 existing tests of the search, the client and the whole service are adapted to several sites. None is removed unless a new one proves the same, and the summary names each.

## Mocking and stubbing

- **No test calls a real site.** Every address comes from the test itself; there is no default address.
- Fakes or Mockito only for the ports of the use cases. The circuit is always the real library.
- In `search-service` the three sites are always WireMock and Redis is always a real container.
- The stand-in files of `infra/docker-compose/wiremock/` are the same ones Compose uses, and a test checks each against C2. Broken bodies, wrong names, delays and lost connections are added by each test in code.

## Time

- The circuit and the use cases get their time from a clock that the test moves. No test waits 30 s for a circuit.
- Tests of time limits give the client short limits; one test checks the real defaults.
- Tests with threads wait for a signal and not for a fixed time, so that they do not fail on a slow machine.

## Test data

- BOG to MAD and BOG to BCN, 30 days ahead, 1 adult, ECONOMY, USD; variations change one field at a time.
- Flights, prices, links and tokens are invented. Links use `example.com`.
- The load test departs from Buenos Aires (EZE), which no other check of the stack uses.
- Each test uses its own offers or clears `search:*` first, so tests can run in any order.

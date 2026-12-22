# Tech Stack Decisions - u3-provider-ignav

Inputs: project Tech Stack and ADR 0002, ADR 0005, ADR 0007, `construction/u3-provider-ignav/functional-design/functional-spec.md` and `rules.md`, `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md`, `inception/delivery-planning/bolt-plan.md` (B3 spikes), `nfr-requirements-questions.md`. Everything below is inside the affirmed Tech Stack; no new ADR is needed. ADR 0007 gets a short addition: links reserve calls like searches.

| Area | Choice | Why | Alternative not taken |
| --- | --- | --- | --- |
| Language and framework | Java 25, Spring Boot 4, the existing service | Already in place | - |
| Calls to Ignav | Spring `RestClient` on the JDK client, HTTP/1.1, redirects off | Already in place and traced | A generated client: many unused operations, and Ignav's types would spread |
| Total time limit in the adapter | Resilience4j time limiter around the whole call, with the client's own limits as a second guard | The client's limit ends when the answer starts, so a slow body can pass it. `search-service` already solves it this way, and U7 adds the circuit breaker in the same place | Client limits alone |
| Reading prices | JSON numbers read directly as `BigDecimal` | BR3.2 and the project rule on money; reading through `double` could change digits | - |
| Safety switch | One setting read at start, checked by one domain rule before any client is built | BR1.2, BR1.3 | Choosing the address by configuration alone: the gap found in the phase 0 stub |
| Stored links and claims | Redis, in `search-service`, always with an expiry and under the same prefix as stored searches | The store is already there, and one clear command removes all of it | Memory of the service: fails with two instances or a restart |
| Taking and ending a claim | One Lua script for each step | Nothing can run between the check and the change; same approach as the quota | A lock library: a new dependency for one small rule |
| Waiting for another press | Reading the claim every 100 ms on a virtual thread, up to the time limit | Simple, and at most 45 small reads per press | Redis publish and subscribe: a message can be missed, so reading is still needed |
| Stand-in | WireMock with stubs in Ignav's published format, the same files for Compose and tests | Team Testing Posture | Recording real answers: needs the key and spends calls |
| Checking the stubs | A trimmed copy of Ignav's specification in the test resources, used with the validator already in the service | Finds stubs that differ from what Ignav publishes | Trusting hand-written stubs, as in phase 0 |
| Tests | JUnit 5, Mockito, AssertJ, ArchUnit, Testcontainers, WireMock | Team Testing Posture | - |

## Spikes before production code

Each has a note in `docs/learning/` with its outcome (B3, learning plan):

| Spike | Question it answers |
| --- | --- |
| Ignav response mapping | Do the published answers map to C2 with no guess, with exact prices, no return leg, empty optional fields and missing times? |
| WireMock stubs from a specification | Can one set of stubs serve Compose and tests, cover every error, and be validated against the specification? |
| One call for presses at the same time | Do 50 presses make one call with two service instances, and what happens when the first one dies? |

## To verify before use

- The Resilience4j module already used by `search-service` works in the adapter with the same version.
- Whether the JSON reader keeps every digit of a number read as `BigDecimal` in this Spring Boot version.

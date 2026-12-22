# Code Generation Plan - u2-search-service

## Summary

- Builds: the real search service in place of the stub: airport suggestions, validated searches with stored results, quota protection and prices in three currencies, and offer details; first the three phase 1 spikes with their learning notes
- Touches: `services/search-service/`, `services/api-gateway/` (routes, pool, error handler, spans), `contracts/`, `infra/config/`, `infra/docker-compose/`, `scripts/`, `.github/workflows/ci-search-service.yml`, `docs/learning/`, `docs/03`, `docs/04`, `docs/05`, `docs/08`
- Tests: about 150: about 85 unit tests and 65 integration, contract and architecture tests, with a real Redis container and WireMock, plus the extended `scripts/verify.sh`

## Inputs

This Unit's `functional-design/`, `nfr-requirements/`, `nfr-design/` and `infrastructure-design/`; `inception/contract-design/contract-summary.md` (C1, C2, C7, C8); `inception/user-stories/stories.md` (US2.1, US2.2, US2.3, US2.5, US2.6, US2.7, service side); `inception/delivery-planning/bolt-plan.md` (B2); `docs/02`, `docs/03`, `docs/09`; ADR 0007.

## Order of work

The team's Testing Contract is `custom`. Failing tests come first for the domain and for two behaviors: partial results (Step 7) and quota (Steps 5, 7 and 8). Adapters, configuration and the gateway are implemented first and then tested, before moving on. The spikes come before everything and are not held to this order. The full contract is at the end of this file.

## Story-to-step traceability

| Story | Steps |
| --- | --- |
| US2.1 Airport suggestions (F1-2) | 2, 6, 11, 12, 14 |
| US2.2 Search form, service side | 2, 4, 7, 12 |
| US2.3 Results, service side | 5, 7, 10, 12 |
| US2.5 Failures and time limit | 7, 10, 12, 15 |
| US2.6 Prices in the chosen currency | 2, 5, 11, 12 |
| US2.7 Stored results and quota (F1-4) | 1, 5, 7, 8, 9, 13, 16, 17 |

## Steps

### Step 1: Spikes and learning notes (before any production code)
- [x] Spike 1, Resilience4j time limiter: does it stop at 3 s for connect, wait and body, free the thread, and keep the correlation ID and the trace? Which release and modules work with Spring Boot 4?
- [x] Spike 2, Redis stored results with expiry: how are results written, expired and read after a format change; what happens at the memory limit with `volatile-ttl`; how does the client behave when Redis is down from the start, and does it repeat a command after a reconnection?
- [x] Spike 3, quota counters: with 50 threads and one call left, is exactly one call made; does the counter survive a Redis restart?
- [x] Run each one for real, in a small throwaway project in `.spikes/` with its own Redis container. Nothing from it is committed; the folder and its containers are removed at the end of this step
- [x] Write `docs/learning/phase-1-time-limiter.md`, `phase-1-redis-stored-results.md` and `phase-1-quota-counters.md`: what it is, why it is used here, how it is implemented, how it is tested, and a "Spike" section with what was run and its real outcome
- [x] **Stop rule**: if an outcome contradicts the design, the build stops and you decide before any production code is written
- Traces: project correction (learning plan); B2 spikes; tech-stack-decisions.md

### Step 2: Contracts first
- [x] `contracts/openapi/public-search.yaml`: `approximate` becomes `approximatePrice` (Offer and `alsoAvailableAt`), required on Offer; `fromCache` required and filled from phase 1; airports `query` without minimum length; `GET /offers/{offerId}` describes the stored result, limits the ID to 512 characters and adds `400` and `503`; `POST /searches` adds `413`; the meaning of `price`
- [x] `contracts/openapi/provider-internal.yaml`: meaning of `price`; `providerOfferId` of 1 to 256 printable ASCII characters; the re-check is only for providers asked live
- [x] `contracts/config/exchange-rates.schema.yaml` (C7) and `infra/config/exchange-rates.yaml` (USD 1, EUR 0.90, COP 4000, version 2026-12-21)
- [x] `contracts/README.md`: new problem types `/problems/payload-too-large` and `/problems/offer-unavailable`, and who owns each
- [x] Update the contract tests of the frontend and of `provider-ignav` only if a changed field breaks them
- Traces: project rule (contract first); functional-spec.md contract corrections; AC2.6.x, AC2.7.1

### Step 3: Libraries and test runner
- [x] `services/search-service/pom.xml`: Spring Data Redis, Resilience4j time limiter and bulkhead (release chosen in Step 1), context propagation if it is not already present; Testcontainers is already there. Description no longer says "stub"
- [x] A shared Redis container for tests that uses the image named in the Compose file, and a test that fails when the two differ
- [x] Run the commands of `unit-test-instructions.md` once and confirm the existing tests pass
- Traces: NFR10.1, NFR12.1, cicd-pipeline.md; Testing Contract runner step

### Step 4: Request rules, test first
- [x] Red: tests for `Passengers`, `SearchRequest` and its validation: every invalid field reported at once, date limits at UTC-12 and plus 330 days with a fixed clock, same-day return, airports unknown or equal, 1 to 9 passengers, infants against adults, lists of cabins and currencies
- [x] Green: `domain/Passengers`, `Cabin`, `Currency`, `SearchRequest`, `SearchRequestValidator`, `FieldError`
- [x] Red, then green: `SearchKey` with one fixed form and its SHA-256 fingerprint: equal searches match, any different field does not, defaults and a missing return date have one form
- Traces: BR2.1 to BR2.6, BR4.2; AC2.2.x

### Step 5: Offers, prices and limits, test first
- [x] Red: `Money` and `PriceConverter`: same currency kept, conversion with one final half-even rounding, 2 decimals for USD and EUR and 0 for COP, approximate mark
- [x] Red: `ProviderOffer` acceptance: each broken field leaves the offer out with a reason, repeated IDs, currency without a rate; `BookingLink` accepts only `https`
- [x] Red: `OfferId` round trip, unreadable text, over 512 characters, unknown provider, fingerprint format; `ItineraryKey`; offer order; `SearchStatus` for every combination of outcomes
- [x] Red: `ProviderProfile` cut-offs (1000 gives 900, 250 gives 225, daily cap as it is) and `QuotaPeriods` in UTC, with the periods to keep
- [x] Green: those types plus `Slice`, `Segment`, `Offer`, `ProviderOutcome`, `SearchResult`, `ExchangeRates`
- [x] Remove `StubOffer`, `StubSearchResult`, `StubSearchRequest` and their tests; what they proved is covered by the new ones
- Traces: BR3.2 to BR3.6, BR5.2, BR5.3, BR6.1 to BR6.3, BR7.3; NFR9.6, NFR9.8; AC2.3.x, AC2.6.x

### Step 6: Airport matching, test first
- [x] Red: match by code, city and name without case or accents; order and limit of 10; each airport once; under 2 characters gives an empty list
- [x] Green: `domain/Airport`, `AirportDirectory` (in-memory array prepared once)
- Traces: BR1.1 to BR1.3; NFR2.2; AC2.1.x

### Step 7: Use cases, test first
- [x] Red: `SearchFlightsTest` with fake ports: stored result used before the quota; not found reserves, calls, settles and stores; limit reached gives `PARTIAL` with no offers; Redis down makes no call and gives no provider; timeout and error give the right settlement; simulated, real and unknown answers; a failed store or settle still returns the offers; full semaphore makes no reservation; every outcome is measured
- [x] Red: `GetOfferTest`: priced in another currency, gone, other passengers, unreadable ID, Redis down
- [x] Green: `application/SearchFlights`, `GetOffer`, `SuggestAirports`, and the ports `ProviderSearchPort`, `StoredResultsPort`, `QuotaPort`, `AirportsPort`, `RatesPort`, `SearchMetricsPort`; `Reservation` and the enumeration of call results, which the provider client must choose from
- Traces: BR3.1 to BR3.8, BR4.1 to BR4.5, BR5.1, BR5.4 to BR5.7, BR7.1, BR7.2, BR7.4; NFR17.2; AC2.5.x, AC2.7.x

### Step 8: Quota counters in Redis, test first
- [x] Red (Redis container): 50 threads with one call left make one reservation; each limit refuses; nothing changes on refusal; settle for every row of the security design's table; never below zero; settle after midnight uses the original periods; old fields removed and at most 7 kept; 30 failed calls stop the 31st; two service instances share the limit
- [x] Green: `adapters/out/redis/RedisQuotaAdapter` with `reserve.lua` and `settle.lua` on the hash `quota:{provider}`, fields `lifetime`, `month:yyyy-MM`, `day:yyyy-MM-dd`, `failed:yyyy-MM-dd`
- Traces: BR5.1 to BR5.7; entities.md `UsageCounter`, `Reservation`; NFR16.4, NFR17.1, NFR17.4, NFR17.9; ADR 0007

### Step 9: Redis client and stored results (implement, then test)
- [x] Client settings: 200 ms to connect and per command, refused while disconnected, at most 2 s between attempts, connection in the background from the start, no command sent again after a reconnection
- [x] `RedisStoredResultsAdapter`: key `search:v1:{provider}:{fingerprint}`, JSON of `StoredResult` (`formatVersion`, `passengers`, `offers`), 30-minute expiry in the same command, nothing over 1 MB stored, an unreadable entry treated as absent
- [x] Settle and store sent together under one 200 ms limit
- [x] Tests: write, read, expiry, other version, too large, full Redis keeps the counters, paused Redis stops at 200 ms, connection cut during a settle does not repeat it
- Traces: BR4.1 to BR4.5; entities.md `StoredResult`; NFR1.1, NFR2.4, NFR4.4, NFR4.5, NFR16.5, NFR16.6

### Step 10: Provider client (implement, then test)
- [x] `IgnavProviderClient` rewritten: 50 calls at once, 3 s time limit on a virtual thread with cancellation, 1 s to connect, answer cut at 5 MB, correlation ID and trace carried to that thread, `preferredCurrency` sent, `realCall` read as true, false or absent
- [x] Failures classified in this order: never sent, timeout, connection lost, error answer, too large, unreadable, other provider
- [x] Tests with WireMock: good answer, bad offers left out, 500, malformed, other provider, no `realCall`, over 5 MB, slow body over 3 s, connection refused, unknown host, connect timeout, header sent, C2 contract
- Traces: BR3.1 to BR3.3, BR3.7, BR5.4, BR5.7; NFR1.2, NFR4.1, NFR9.5, NFR11.3

### Step 11: Reference data and settings (implement, then test)
- [x] Airport snapshot from OurAirports, reduced to the needed columns, with a file beside it giving source, date, license and the steps to rebuild it. The license is checked first; if it does not allow redistribution, the static list of FR2.2 is used and you are told. The download happens once, by hand, never in the build or at start
- [x] `ExchangeRatesFile` and `ProviderSettings` read and checked at start; each failure stops the service with one line naming the file or setting
- [x] Tests: snapshot loads and holds BOG, MAD and SCL; missing, empty and invalid files; rate of 0; limit of 0; rate file against its schema
- Traces: BR1.4; entities.md `Airport`, `ExchangeRates`, `ProviderProfile`; NFR10.2, NFR13.2

### Step 12: Web layer (implement, then test)
- [x] `AirportController`, `SearchController`, `OfferController`; body limit of 16 KB before parsing, with and without a declared length
- [x] `ProblemAdvice` builds every problem: `400` with all fields, `404`, `410`, `413`, `503` of both types, `500` with a fixed text
- [x] Tests: each status of the three operations against C1, wrong types reported by field, no token needed, no internal text in any error
- Traces: BR1.3, BR2.1, BR3.4, BR7.2 to BR7.4; C1; NFR9.1, NFR9.4, NFR9.7, NFR12.4

### Step 13: Logs, metrics and traces (implement, then test)
- [x] The six metrics of `monitoring-design.md`, with quota values read every 30 s; one log line per outcome; Redis down and back logged once each; `reservation not settled` line
- [x] `provider.search` span; `correlation.id` kept from the start of each observation, so Redis spans carry it; route in place of the address for offer details; Redis health check off
- [x] Tests: metric names and labels, correlation ID on Redis and adapter spans, no offer ID in a span, health `UP` with Redis down
- Traces: BR3.7, BR3.8; NFR11.1 to NFR11.12, NFR13.3, NFR15.1, NFR15.2

### Step 14: Whole-service tests
- [x] Search twice (second from the store), offer details after it, longest path under 3.8 s, start with Redis down and recovery within 10 s, Redis stopped for 60 s and back, stop during a search settles the reservation
- [x] ArchUnit: only the Redis adapter uses Spring Data Redis, only the provider adapter uses Resilience4j, and the existing layer rules
- Traces: NFR1.1, NFR4.2 to NFR4.4, NFR12.2, NFR13.4

### Step 15: Gateway (implement, then test)
- [x] Routes for `/api/v1/airports`, `/api/v1/searches` and `/api/v1/offers/**` in place of `/api/v1/**`; pool of fixed size 50 with a 500 ms wait
- [x] `GatewayProblemHandler`: the pool's own timeout answers `503`, checked before the general timeout; offer IDs hidden in spans
- [x] Tests: the three routes, any other path `404`, pool full gives `503`, no offer ID in a span, existing tests adapted
- Traces: C8; NFR9.3, NFR15.1, NFR16.3

### Step 16: Compose
- [x] `redis`: append-only file every second, no snapshots, 80 MB, `volatile-ttl`, volume `redis-data`. `search-service`: Redis address, rate file mounted read-only, limits from variables, start after Redis has started
- [x] A second WireMock mapping: BOG to SCL answers after 1.5 s, for the load check
- [x] `application-*.yml` of the service: `local`, `test` (no default adapter address) and `aws` (names only)
- Traces: infrastructure-specification.md; NFR9.2, NFR9.9, NFR13.1, NFR16.1, NFR16.2, NFR17.3, NFR17.5

### Step 17: Scripts and CI
- [x] `scripts/verify.sh`: the nine steps of `cicd-pipeline.md`. It deletes only keys that start with `search:` and its own `quota:VERIFY`
- [x] `scripts/measure-search.sh`: cached search, airports, offer details, and 20 different searches at once
- [x] `.github/workflows/ci-search-service.yml`: path filter with the rate file and the Compose file
- Traces: cicd-pipeline.md; NFR2.1 to NFR2.3, NFR16.3, NFR17.5

### Step 18: Documentation
- [x] `services/search-service/README.md`: start, settings, tests, useful Prometheus queries, and the owner tasks (set a counter, clear only stored results, switch Ignav to real calls, raise a limit)
- [x] `infra/docker-compose/README.md`: the Redis volume, that `docker compose down -v` deletes it and resets the quota counters, that Ignav's own dashboard is the source of truth for the real allowance used, and the new settings
- [x] `services/api-gateway/README.md`: routes and pool
- [x] `docs/03` (stored-result key, counters, failed-call limit, reservation), `docs/04` (offer details, `approximatePrice`, `fromCache`, new problems), `docs/05` (reserve and settle in the search flow), `docs/08` (Redis persistence). Only the lines this Unit changes. The project rules ask for this when a decision becomes final
- Traces: BR8.2; NFR17.7, NFR17.8; project rule on `docs/`

### Step 19: Run everything and record it
- [x] Every command of `unit-test-instructions.md`, then `scripts/verify.sh` and `scripts/measure-search.sh` on the real stack, with the owner tasks run once
- [x] `code-summary.md`, `source-manifest.json`, `traceability.json`
- Traces: B2 "Done when"

## Notes

- Every stored field comes from `entities.md`. Nothing is added to the data model beyond it.
- `.spikes/` is temporary and never committed.
- The files ending in `mvnw.cmd` that Git shows as changed are not part of this Unit and stay out of its commits.
- The gateway applies its connection wait, connect limit and answer limit one after the other, so its worst case is 5.5 s, inside the browser's 10 s. This closes the point left open by the phase 0 gateway note.
- Nothing is committed or pushed until you ask.

## Testing Contract

```json
{
  "version": 1,
  "methodology": "custom",
  "source": "team",
  "ordering": "We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.",
  "scope": "mvp",
  "test_strategy": "standard",
  "project_type": "greenfield",
  "applicable_notes": [
    {
      "layer": "org",
      "text": "We treat tests as a first-class deliverable in every Bolt. The specific\nmethodology (TDD, BDD, ATDD, or classic test-after) is affirmed at\npractices-discovery and recorded in `team.md` under this heading with explicit\n`Methodology` and `Ordering` fields; Code Generation resolves those fields\nindependently from coverage, tooling, and scope notes.\n\nWhen no posture has been affirmed, our default per scope is:\n- **Methodology**: test-after\n- **Ordering**: implement each applicable testable layer, then write and run\n  that layer's tests.\n- `mvp`, `enterprise`, `feature`, `infra` add an 80% line-coverage\n  floor and CI execution before merge.\n- `bugfix`, `security-patch` add a targeted regression for the specific\n  bug/vulnerability and require the existing suite to remain green.\n- `express` uses the Minimal strategy: requirement-driven unit tests (one per\n  requirement, with a happy-path floor per component); existing tests remain\n  green.\n- `poc`, `refactor`, `workshop`, `classic` add no extra new-test floor and require the\n  existing suite to remain green.\n\nThe active `Test Strategy` still applies in every scope and determines test\nvolume/types. Scope floors are additive; they never reduce or replace the\nselected strategy.\n\nBuild and Test verifies defined coverage floors and affirmed quality targets;\nthey may not be weakened to make a step pass.\n\nAffirm a stricter posture in `team.md` if the team commits to one."
    },
    {
      "layer": "team",
      "text": "- **Methodology**: custom\n- **Methodology evidence**: Interview Q3 chose a mixed cadence: test-first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results), test-after for adapters and the frontend. No single methodology value covers both, so the value is `custom`.\n- **Ordering**: We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.\n- Tests are a first-class deliverable of every story; the definition of done requires tests passing. A phase's spikes come before production code and are not held to this ordering.\n- Coverage floors, measured with JaCoCo and enforced in CI: at least 80% line coverage of each service's domain layer, and at least 70% line coverage of each service as a whole.\n- Domain logic: unit tests with JUnit 5, Mockito and AssertJ.\n- Persistence, messaging and concurrency: integration tests with Spring Boot Test and Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.\n- External providers: WireMock stubs. Automated tests never call real provider APIs.\n- Contracts: adapters and the public API are validated against the OpenAPI and JSON Schema files in `contracts/`.\n- The seat-hold concurrency test (50 threads against the same seat, exactly one winner) is mandatory for `skyroute-air`.\n- Idempotency: API tests reuse the same `Idempotency-Key` and prove that retries never create duplicates.\n- Security: per-service tests prove that booking endpoints require a valid JWT and that users can only access their own bookings.\n- Architecture: ArchUnit tests enforce the hexagonal dependency rules in every backend service.\n- Frontend: component and service tests with Vitest and Angular Testing Library; accessibility checked with axe in CI.\n- End to end: Playwright grows with each phase (search in phase 1, comparison in phase 2, booking in phase 3) and runs through `e2e.yml` against the Compose stack on pull requests to `main`.\n- Load: k6 against the p95 targets in `docs/06-non-functional-requirements.md`: search in phase 2 with one provider failing, seat hold in phase 3.\n- Static analysis: SonarCloud in CI, with no blocking issues.\n- CI runs every test level above before merge; a failing check blocks the pull request. Coverage floors and quality targets are never lowered to make a step pass."
    },
    {
      "layer": "project",
      "text": "- Domain logic: unit tests with JUnit 5, Mockito and AssertJ; at least 80% coverage of the domain layer.\n- Persistence, messaging and concurrency: integration tests with Testcontainers (PostgreSQL, Redis, LocalStack). No in-memory database substitutes.\n- External providers: WireMock stubs. Automated tests never call real provider APIs.\n- The seat-hold concurrency test (50 threads, exactly one winner) is mandatory for `skyroute-air`.\n- Critical user flows are covered by Playwright end-to-end tests."
    }
  ],
  "obligations": {
    "strategy": "standard",
    "strategy_volume": [
      "Five to eight tests per component.",
      "Unit tests plus integration tests for key boundaries.",
      "Add E2E, performance, or security tests when requirements demand them."
    ],
    "scope_floor": [
      "Meet an 80% line-coverage floor.",
      "Run the selected tests in CI before merge."
    ],
    "combination_rule": "Apply every selected-strategy obligation and every scope-floor obligation; neither replaces the other, and a targeted scope regression may add the narrowest necessary test type beyond the strategy default."
  },
  "plan_profile": {
    "methodology": "custom",
    "runner_step": "Bootstrap the minimal test runner/configuration and record the exact unit-scoped command.",
    "runner_ready_before_first_test": true,
    "testable_layers": [
      "Data model / database behavior",
      "Repository / data access",
      "Business logic",
      "API / endpoint",
      "Frontend behavior"
    ],
    "steps": [
      "Project structure and production configuration skeleton.",
      "Bootstrap the minimal test runner/configuration and record the exact unit-scoped command.",
      "Custom ordering - We write the failing tests first for domain logic and for the critical behaviors (seat concurrency, idempotency, outbox, partial results) and then implement them, while for adapters and the frontend we implement each layer first and then write and run its tests before moving on.",
      "Implementation and tests - preserve that exact ordering; do not convert it to layer-local TDD.",
      "Environment/build configuration.",
      "Documentation and traceability."
    ]
  },
  "input_sha256": "sha256:d42635ab69b5f530c535bccd697f32a85f169a0ad5a9768e7c9b3d47951ee9ae",
  "contract_sha256": "sha256:c0d8b6755803d3181a88a6670477dc1431308d393b39d3a796379d852defb2b0"
}
```

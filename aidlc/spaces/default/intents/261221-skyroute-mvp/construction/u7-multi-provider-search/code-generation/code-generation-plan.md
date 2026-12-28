# Code Generation Plan - u7-multi-provider-search

## Summary

- Builds: one search over three sites with retry, circuit breaker, one card for each flight and three tags; calls already used (F2-10); whole search time at the gateway and a dashboard (F2-11); the k6 load test; first three spikes with their learning notes
- Touches: `services/search-service/`, `services/api-gateway/`, `contracts/`, `infra/docker-compose/`, `scripts/`, `tests/load/`, `e2e.yml`, `ci-search-service.yml`, one test of `provider-ignav`, `docs/02` to `docs/08`, `docs/learning/`, README files
- Tests: about 190 new and 60 adapted: about 110 unit tests and 80 integration, contract and architecture tests with WireMock and a real Redis; the test of the load script, the extended `scripts/verify.sh`, and the complete load test. No test calls a real site

## Inputs

This Unit's `functional-design/`, `nfr-requirements/`, `nfr-design/` and `infrastructure-design/`; `inception/contract-design/contract-summary.md` (C1, C2, C8); `inception/user-stories/stories.md`; `inception/delivery-planning/bolt-plan.md` (B5); `docs/02` to `docs/09`; ADR 0002 and ADR 0007.

## Order of work

The team's Testing Contract is `custom`. Failing tests come first for the domain rules, for the use cases and for partial results, which here include the circuit, the retry and the allowance. The HTTP client, Redis, web, settings, gateway and measurements are implemented first and then tested, before moving on. The spikes come before everything and are not held to this order. The full contract is at the end of this file.

The steps follow the four pull requests of the functional specification. Each part ends with its tests passing, and its state is kept as a Git patch in `target/u7/`, which Git ignores, so that you can have four separate pull requests at the end.

| Part | Pull request | Steps |
| --- | --- | --- |
| - | With part 1 | 1 |
| 1 | Calls already used (F2-10) | 2, 3 |
| 2 | Search of several sites | 4 to 14 |
| 3 | Whole search time (F2-11) and dashboard | 15 to 17 |
| 4 | Load test | 18 to 20 |
| - | Each with its own part | 21, 22 |

## Story-to-step traceability

| Story | Steps |
| --- | --- |
| US2.7 Get repeated searches fast (rest) | 8, 10, 18, 20 |
| US3.1 Compare three providers in one search | 1, 4, 7, 8, 9, 10, 11, 12, 13, 14 |
| US3.2 Keep searching when a provider fails | 1, 6, 7, 8, 9, 14, 18, 20 |
| US3.3 See each flight once with every site's price | 4, 5, 8, 12, 14 |
| US3.4 Spot the cheapest and the fastest | 5, 8, 12 |
| US3.5 See the best overall flight | 5, 8, 11, 12 |
| US3.8 and US3.9, their data only (the page is U8) | 5, 8, 12 |
| US3.11 Watch provider health in numbers | 11, 15, 16, 17 |
| F2-10 Calls already used | 2, 3 |
| F2-11 Whole search time at the gateway | 15, 16, 17 |

## Safety while building

- Nobody reads, prints or creates `infra/docker-compose/.env`. No command prints the resolved Compose settings.
- No step calls `ignav.com`, SerpApi or any other site. `IGNAV_REAL_API` stays `false` in every run, and each run starts with the mode check.
- Your stack is running. `verify.sh` replaces the changed containers with new versions and stops and starts some for a moment, as it always does.
- The complete load test (step 20) needs your stack stopped. **Approving this plan allows me to stop it with `stop`, which deletes nothing, and to start it again afterwards.** No volume of your stack is deleted at any time.
- The load test creates and removes only containers, network and volumes of its own project, `skyroute-load`.
- Downloads: the circuit breaker module from Maven Central and the k6 image from Docker Hub.

## Steps

### Step 1: Spikes and learning notes (before any production code)
- [x] Spike 1, circuit breaker with retry: with the Resilience4j version in use, is there one trial at a time under 50 threads; does a trial that is given back leave the next search free to try; can late calls be left out; does the circuit follow a clock that the test controls?
- [x] Spike 2, three sites at once: do time limits, cancelled calls, correlation ID and trace hold when three calls run together, 20 searches at a time, and is every thread, place and connection given back?
- [x] Spike 3, k6: can one script keep 10 travelers and 20 at once, check each answer, name the search that failed and end with an error when a target is missed; does the chosen version run on Docker for Windows without special rights; how much memory do it and the stand-ins need?
- [x] Run each one for real in a throwaway folder `.spikes/` with its own containers. Nothing from it is committed; the folder and its containers are removed at the end of this step
- [x] Write `docs/learning/phase-2-circuit-breaker-and-retry.md`, `phase-2-three-sites-at-once.md`, `phase-2-load-test-with-k6.md` and, without a spike, `phase-2-same-flight-at-several-sites.md`: what it is, why it is used here, how it is implemented, how it is tested, and a "Spike" section with what was run and its real outcome
- [x] **Stop rule**: if an outcome contradicts the design, the build stops and you decide before any production code is written. One exception is already designed: if the library cannot give back a trial, our own code counts the trials
- Traces: project correction (learning plan); tech-stack-decisions.md, Spikes

### Step 2: Calls already used, test first
- [x] Run commands 1 and 2 of `unit-test-instructions.md` once and confirm that the existing tests pass
- [x] Red: `ProviderProfileTest`: the sum, the limit given to the counter (898 for 1,000 and 2; 0 when more than the cut-off is used), and that the monthly, daily and failed limits do not change
- [x] Green: `ProviderProfile.callsAlreadyUsed`
- Traces: BR6.1, BR6.2; NFR17.3

### Step 3: Calls already used, counter and settings (implement, then test)
- [x] `RedisQuotaAdapter` passes the lower limit to `reserve.lua`, which does not change; `skyroute.quota.used` shows the sum
- [x] Setting `IGNAV_CALLS_ALREADY_USED`, 0 by default, checked at start, with a warning at or over the cut-off; Compose and `.env.example` (names only)
- [x] Tests with Redis: refused exactly at the sum, 50 reservations at once with one call left, nothing written to the counter; start with a negative number, a text and a number over the cut-off
- [x] `services/search-service/README.md` and `providers/provider-ignav/README.md`: the setting replaces the counter written by hand
- Traces: WF4; BR6.1, BR6.2; NFR11.7, NFR13.2, NFR17.3

### Step 4: Contracts first
- [x] `contracts/openapi/public-search.yaml` (C1): `alsoAvailableAt` gains `offerId` (required) and `bookingLinkOnRequest`; `tags` and the order described as filled; `503` of a search with open circuits; `503` of offer details asked live; form of `carrier` and `flightNumber`
- [x] `contracts/openapi/provider-internal.yaml` (C2): 4 s for SERPAPI and SKYROUTE_AIR, one repeated call after a failure, `400` and `502` of the live check, form of SKYROUTE_AIR offer IDs and of flight numbers
- [x] `contracts/README.md`: the internal header `X-Search-Summary` with its four values (C8), and where `no-provider-available` now also applies
- [x] The contract tests of the three services and the frontend still pass
- Traces: project rule (contract first); functional-spec.md, Contract changes

### Step 5: Same flight, score, tags and status, test first
- [x] Red: `OfferGroupingTest`: same flights, another date, another return, zeros at the start of the number, unusual forms kept apart and counted, the cheapest site as card, ties, one entry for each other site, the same site twice
- [x] Red: `BestScoreTest` and `SearchTagsTest`: weights, six decimals, one very expensive offer, ties of each tag, one offer with three tags, no offers
- [x] Red: `SearchStatusTest` (every row of "Provider outcomes to answer"), `SearchSummaryTest` (four values, stored only when every site that can be stored was), `OfferScreeningTest` (200 cheapest usable offers in one currency) and `OfferIdTest` (form of SKYROUTE_AIR IDs)
- [x] Red: the order of the answer never depends on which site ended first
- [x] Green: `OfferGrouping`, `OtherSite`, `BestScore`, `BestWeights`, `SearchTags`, `SearchSummary`; `Offer.alsoAvailableAt`; `ItineraryKey` without zeros at the start; `LeftOutReason` with `over_limit`, `same_flight` and `offer_id`
- Traces: BR3.1, BR3.2, BR4.1 to BR4.3, BR5.1 to BR5.5, BR7.2; NFR2.2, NFR9.3, NFR12.5, NFR16.3

### Step 6: Circuit, test first
- [x] Red: `SiteCircuitTest`, with a controlled clock and the real library: 9 failures, 5 of 10, 30 s, one trial among 50 threads, a trial that is good, failed or given back, late calls ignored, a retry only while closed, one circuit for each site
- [x] Green: the port `CircuitPort` with its pass (good, failed, given back) in `application`; the adapter with Resilience4j in `adapters/out/circuit`; the lines "circuit opened" and "circuit closed"; `resilience4j-circuitbreaker` in `pom.xml` at the version already in use
- Traces: BR2.1 to BR2.4; NFR4.3, NFR4.4, NFR11.4

### Step 7: The part of one site, test first
- [x] Red: `AskSiteTest`, with fake ports: stored result before circuit and allowance; circuit, place and reservation refusing, each giving back what was taken; every row of "Every end of a call" with its outcome, circuit, retry and settlement
- [x] Red: retry: failure at 1.9 s and at 2.1 s, wait and settlement together, new reservation, limit reached or Redis down before the second call, circuit opened meanwhile, only the time that is left, never a third call, a cancelled wait
- [x] Red: an unexpected error at each point gives back pass and place and settles once
- [x] Green: `AskSite`, with the fixed end time; `OutcomeReason` with separate reasons for `4xx` and `5xx`; `ProviderSearchPort` with the time left and the live check
- Traces: WF2; BR1.2, BR1.4 to BR1.6, BR2.2 to BR2.4, BR3.3; NFR1.4, NFR4.2, NFR17.1, NFR17.2, NFR17.4

### Step 8: Search and offer details, test first
- [x] Red: `SearchFlightsTest`: three parts at the same time, an unexpected error in one, entries in the fixed order, `COMPLETE`, `PARTIAL` and none, offers counted on cards and as other sites, one site switched off; the existing tests adapted to `AskSite`
- [x] Red: `GetOfferTest`: details asked live for SKYROUTE_AIR, each failure with its answer, wrong ID or site switched off without a call; `RequestBookingLinkTest`: the site of the offer is used, also for the ID of another site
- [x] Green: `SearchFlights`, `GetOffer`, `RequestBookingLink`
- Traces: WF1, WF3; BR1.1 to BR1.3, BR1.6, BR3.1 to BR3.3, BR8.1, BR8.2; NFR1.6, NFR4.1, NFR4.5 to NFR4.7

### Step 9: Client for the sites (implement, then test)
- [x] `ProviderClient` replaces `IgnavProviderClient`, one object for each site: fixed address, 50 places shared by searches, links and live checks, end time given by the caller, no redirect, 2 MB read one offer at a time, name of the site checked
- [x] Tests with WireMock, for the three sites where they differ: every row of "Every end of a call"; 2 MB and one byte more; slow body; connection closed at the limit; 51st call; live check with `410`, `502` and an odd ID; correlation ID on each call; the existing link tests
- Traces: BR1.4, BR8.1, BR8.2; NFR1.5, NFR9.2 to NFR9.4, NFR11.2, NFR16.2, NFR16.4

### Step 10: Stored results (implement, then test)
- [x] `RedisStoredResultsAdapter` stops writing at 1 MB. Keys and format do not change
- [x] Tests with Redis: 1 MB and one byte more, an entry written by phase 1 is still read, two sites with the same search
- Traces: BR1.6; NFR2.1, NFR16.1

### Step 11: Settings and start (implement, then test)
- [x] `application.yml` and `SearchProperties`: a block for each site (switch, address, limits, allowance), the circuit (10, 50%, 30 s), the retry (2 s, 200 ms), the weights (60, 30, 10). The two new sites are off by default. The existing names of Ignav's settings stay
- [x] Tests: each broken setting stops the start and is named; no site active; an active site without an address; the default limits against those of the gateway; health `UP` with every site down
- [x] ArchUnit: only `adapters/out/circuit` and the client know Resilience4j; the use cases have no Spring
- Traces: BR6.2; NFR1.5, NFR12.4, NFR13.2, NFR13.3

### Step 12: Web of search-service (implement, then test)
- [x] `SearchResultDto` and `OfferDto`: `tags`, `alsoAvailableAt`, three providers; offer details asked live. The header waits for step 15
- [x] Tests against C1: `COMPLETE`, `PARTIAL`, `503`, a card with other sites, tags, no offers, `404`, `410` and `503` of live details; no internal reason, address or offer ID in errors, logs or spans
- Traces: WF1, WF3; NFR9.7, NFR12.3, NFR15.2

### Step 13: Stand-ins and Compose
- [x] `infra/docker-compose/wiremock/serpapi/` and `skyroute-air/`: Bogota to Barcelona one way and round trip, no offers for every other route, live details, the failure switch. Files for U5 and U6 to replace
- [x] `docker-compose.yml`: the two containers, `search-service` with 704 MB and its settings, start order; its Dockerfile with a heap of 384 MB
- [x] Contract test: every stand-in file is valid against C2; `ci-search-service.yml` runs when these files change
- Traces: BR1.7; NFR9.1, NFR12.3, NFR13.1, NFR16.5, NFR16.6, NFR17.6

### Step 14: Whole service and stack check for several sites
- [x] `WholeServiceTest`: the longest path under 13.1 s with a retry; one site silent; Redis stopped and back; a stop during a search settles every reservation; 20 searches at once with three sites; the daily cap never passed with retries
- [x] `scripts/verify.sh`: the steps of `cicd-pipeline.md` that belong to pull request 2; `scripts/measure-search.sh` counts answers with Ignav `OK`
- [x] Run `verify.sh` and `measure-search.sh` on the real stack
- Traces: NFR1.3, NFR4.1, NFR4.6, NFR4.7, NFR13.4, NFR17.4; reliability-design.md, Existing checks that change

### Step 15: Measurements of search-service and the header (implement, then test)
- [x] `skyroute.provider.retries`, `skyroute.circuit.state`, `skyroute.offers.not.grouped`; quota values for each site; spans `provider.search` and `provider.call`; `attempts` and `received` in the log line
- [x] `X-Search-Summary` on the `200` and `503` of a valid search
- [x] Tests: names, labels and levels; the trace of a search with a retry; one correlation ID in all parts; a site switched off has no metrics; the header on each kind of answer and absent on a `400`
- Traces: BR7.1, BR7.2; NFR11.1 to NFR11.5, NFR15.1, NFR15.2

### Step 16: Gateway (test first for the meaning of the header, then implement and test)
- [x] Red, then green: `SearchSummaryTest` in `domain`: the four values, missing, repeated, other text
- [x] `RemoveRequestHeader=X-Search-Summary`; the header filter for every route; the search time filter for `POST /api/v1/searches`; `skyroute.search.time` with its fixed limits
- [x] Tests: every row of "How the exchange ends", the browser leaving included; the header never sent, on any route or status; a header sent by the browser changes nothing; an error while recording changes no answer; the body is not collected in memory
- Traces: WF5; BR7.3, BR7.4; NFR2.4, NFR4.8, NFR9.5, NFR9.6, NFR11.6, NFR15.1

### Step 17: Dashboard and its check
- [x] `infra/docker-compose/grafana/dashboards/search-across-providers.json` with the rows of `monitoring-design.md`
- [x] `scripts/verify.sh`: every query of the dashboard asked to Prometheus, the header absent, a span for each site
- [x] Run `verify.sh` and look at the dashboard in the browser with real panels, in light and dark
- Traces: NFR11.8 to NFR11.10

### Step 18: Load test and its script
- [x] `ignav`, `serpapi` and `skyroute-air` stand-ins: 50 offers for departures from Buenos Aires, one way and round trip, 20 shared; `StandInAnswersTest` of `provider-ignav` with the new count and one row for each new answer
- [x] `tests/load/`: the k6 script with the nine steps and the checks of BR9.2, `load.settings` (no secret), `README.md`; `k6` in Compose with the profile `load`; the network name as a setting; `.gitignore` with the results folder
- [x] `scripts/load-test.sh complete` and `short`, with the eight safety steps
- [x] `scripts/test-load-test.sh`, with a replaced `docker`: your stack running, real calls on or unreadable, a key present, adapter not running, too little allowance, any Compose call with another project or settings file, `GITHUB_ACTIONS` with other values, clean-up after an error and an interruption
- Traces: WF6; BR9.1 to BR9.5; NFR1.7 to NFR1.10, NFR9.8, NFR10.2, NFR17.5, NFR17.8

### Step 19: Load test on GitHub
- [x] `e2e.yml`: path `tests/`, the test of the script, the short load test after the browser tests, the results kept 30 days also after a failure
- [x] The whole job cannot be run here. Its first run is in the pull request; the time of pull request 2 tells whether 5 minutes are left
- Traces: NFR1.9, NFR1.11; cicd-pipeline.md

### Step 20: Run the load test for real
- [x] `scripts/load-test.sh short` on its own stack, then `complete`, with your stack stopped before and started after
- [x] A missed target is examined and fixed in the code. No target, limit or check is lowered; if it cannot be fixed inside the design, the build stops and you decide
- [x] The measured values in `tests/load/README.md` and `code-summary.md`: each target, the slowest round of the 70, memory of both services, size of Ignav's largest answer
- Traces: BR9.1 to BR9.4, BR10.1; NFR1.1 to NFR1.3, NFR1.7, NFR1.8, NFR2.1 to NFR2.3, NFR16.1, NFR16.8

### Step 21: Documentation
- [x] READMEs of `search-service`, `api-gateway`, `provider-ignav` (the new first step before real calls) and Compose
- [x] `docs/02` to `docs/08`: only the lines this Unit changes, listed in the functional and infrastructure specifications; in `docs/02` the time limits of the other sites and the note about phase 2; ADR 0007 gets a short section on calls already used and on the retry
- [x] `docs/07`: F2-3, F2-4, F2-5, F2-10 and F2-11 as finished
- Traces: BR1.7, BR10.2; NFR13.5, NFR17.7

### Step 22: Run everything and record it
- [x] Every command of `unit-test-instructions.md`, then `verify.sh` and `measure-search.sh` on your stack
- [x] `code-summary.md`, `source-manifest.json`, `traceability.json`; which files belong to which of the four pull requests
- Traces: B5 "Done when"

## Notes

- Nothing new is stored in Redis, and no stored field changes. The new fields of the answer come from `entities.md`.
- Until U8 the results page shows the cards of all sites and ignores tags and other sites. With offers from three sites only on Bogota to Barcelona, today's routes look the same.
- After this Unit you add `IGNAV_CALLS_ALREADY_USED=2` to your `.env`. Nobody else touches that file.
- Not built here: the adapters of SkyRoute Air (U6) and SerpApi (U5), the results page (U8), results site by site (F4-6).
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

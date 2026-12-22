# Code Generation Plan - u3-provider-ignav

## Summary

- Builds: the real Ignav adapter in place of the stub, with real calls off by default, and booking links on request with one reserved call for each offer; first three spikes with their learning notes
- Touches: `providers/provider-ignav/`, `services/search-service/`, `services/api-gateway/` (one time limit), `contracts/`, `infra/docker-compose/`, `scripts/`, two workflows, `docs/learning/`, `docs/02` to `docs/05`, `docs/08`, ADR 0007
- Tests: about 165 new or rewritten: about 100 unit tests and 65 integration, contract and architecture tests, with WireMock and a real Redis container, plus the extended `scripts/verify.sh`. No test calls Ignav

## Inputs

This Unit's `functional-design/`, `nfr-requirements/`, `nfr-design/` and `infrastructure-design/`; `inception/contract-design/contract-summary.md` (C1, C2, C8); `inception/user-stories/stories.md` (US2.4 and US2.6, service side); `inception/delivery-planning/bolt-plan.md` (B3); `docs/02`, `docs/03`, `docs/09`; ADR 0002 and ADR 0007; Ignav's published specification, read on 2026-12-22.

## Order of work

The team's Testing Contract is `custom`. Failing tests come first for the domain rules of both services, for the use cases, and for two behaviors where a mistake spends the allowance: one call for many presses, and settling. Adapters, web, configuration and the gateway are implemented first and then tested, before moving on. The spikes come before everything and are not held to this order. The full contract is at the end of this file.

## Story-to-step traceability

| Story | Steps |
| --- | --- |
| US2.4 Book on the provider's site (F1-3), service side | 2, 6, 7, 10, 11, 12, 13, 14, 17 |
| US2.6 Safe use of the free allowance (F1-4), adapter side | 1, 4, 8, 10, 11, 16, 17, 18 |
| Search with real Ignav data (F1-3) | 1, 2, 4, 5, 7, 8, 9 |

## Safety while building

- Nobody reads, prints or creates `infra/docker-compose/.env`. No command prints the resolved Compose settings.
- No step calls `ignav.com`. No key is used; tests use an invented one.
- `IGNAV_REAL_API` stays `false` in every run of the stack.

## Steps

### Step 1: Spikes and learning notes (before any production code)
- [x] Spike 1, Ignav response mapping: do the published answers map to C2 with no guess: exact prices read as `BigDecimal`, no return leg, empty optional fields, missing times? Can an answer of 5 MB be read one itinerary at a time?
- [x] Spike 2, WireMock stubs from a specification: can one set of files serve Compose and the tests and be validated against a trimmed copy of the specification? Can WireMock serve 20 answers of 5 MB in its 256 MB?
- [x] Spike 3, one call for presses at the same time: with a real Redis, do 50 presses over two instances make one call, and what happens when the first one dies?
- [x] Run each one for real in a throwaway project in `.spikes/` with its own containers. Nothing from it is committed; the folder and its containers are removed at the end of this step
- [x] Write `docs/learning/phase-1-ignav-mapping.md`, `phase-1-wiremock-from-a-specification.md` and `phase-1-one-call-for-many-requests.md`: what it is, why it is used here, how it is implemented, how it is tested, and a "Spike" section with what was run and its real outcome
- [x] **Stop rule**: if an outcome contradicts the design, the build stops and you decide before any production code is written
- Traces: project correction (learning plan); B3 spikes; tech-stack-decisions.md

### Step 2: Contracts first
- [x] `contracts/openapi/provider-internal.yaml` (C2): optional `ProviderOffer.bookingToken` (1 to 2048 printable ASCII characters); new `POST /offers/booking-link` with `bookingToken` and `slices`, answering `200` (`provider`, `realCall`, `available`, `bookingLink`), `400`, `410` and `502`; optional `realCall: true` in the `502` problem; time limits in the texts
- [x] `contracts/openapi/public-search.yaml` (C1): optional `Offer.bookingLinkOnRequest`; new `POST /offers/{offerId}/booking-link` without a body, answering `200` (`available`, `bookingLink`), `404`, `410`, `413` and `503`; time limits in the texts
- [x] `contracts/README.md`: `/problems/provider-paused`, the places where `offer-unavailable`, `payload-too-large` and `service-unavailable` now also apply, and the time limits
- [x] Contract tests of the three services and the frontend still pass; the frontend is not changed beyond the comment about the time limit in `core/api-client.ts`
- Traces: project rule (contract first); functional-spec.md, Contract changes; BR3.4, BR3.7, BR5.1, BR5.4

### Step 3: Libraries and test runner
- [x] `providers/provider-ignav/pom.xml`: Resilience4j time limiter at the version `search-service` uses, and context propagation if it is not present. The description no longer says "stub"
- [x] The trimmed copy of Ignav's specification in the adapter's test resources, with its source and date, and a validator for it beside the one for C2
- [x] Run commands 1, 2 and 3 of `unit-test-instructions.md` once and confirm that the existing tests pass
- Traces: NFR10.1, NFR12.1, NFR12.4; Testing Contract runner step

### Step 4: Adapter, call mode, test first
- [x] Red: `CallModeTest`: every combination of switch, address, key and profile; only the exact text `true` turns real calls on; Ignav's domain refused as stand-in in other letter case, as a subdomain, with a port and with a final dot; blank and malformed keys; the key dropped in stand-in mode and absent from every text form and message
- [x] Green: `domain/CallMode` (`StandIn`, `Real`), `ApiKey`, `InvalidSettingException`
- Traces: BR1.1 to BR1.3, BR1.5; NFR9.2 to NFR9.4, NFR17.1, NFR17.2

### Step 5: Adapter, search rules, test first
- [x] Red: `MarketTest` (currency to country), `ItineraryMapperTest` (slices, marketing carrier, flight number once, local times, price with exact digits and rounding, missing duration, names cut at 60, each reason to leave an itinerary out), `OfferFingerprintTest`, `OfferSelectionTest` (repeated flights, 199, 200 and 201 offers, two currencies)
- [x] Green: `Market`, `Itinerary` and its parts, `ItineraryMapper`, `LeftOutReason`, `OfferFingerprint`, `OfferSelection`, `ProviderOffer`, `Money`
- [x] Remove `IgnavFlight`, `IgnavLeg`, `IgnavPrice`, `IgnavOfferMapper`, `InvalidIgnavOfferException` and their tests; what they proved is covered by the new ones
- Traces: BR2.2 to BR2.5, BR3.1 to BR3.4, BR3.8; NFR4.2, NFR16.2, NFR16.3

### Step 6: Adapter, link rules, test first
- [x] Red: `LinkChoiceTest` (whole trip in one purchase, airline only unless agencies are included, exact flight first, then price, then order, unpriced and other currencies last) and `SafeLinkTest` (no scheme, `http`, `javascript:`, credentials, numeric and local hosts, final dot, over 2048 characters)
- [x] Green: `LinkCandidate`, `LinkChoice`, `SafeLink`
- Traces: BR4.1 to BR4.3; NFR9.6

### Step 7: Adapter, use cases, test first
- [x] Red: `SearchFaresTest` and `FindBookingLinkTest` with a fake Ignav: each result of the table "Failures of Ignav" gives its answer, `realCall` and measurement; a charged failure is marked only in real mode
- [x] Green: `application/SearchFares`, `FindBookingLink`, the ports `IgnavPort` and `IgnavCallsPort`, `CallResult`; the old use case and exceptions are replaced
- Traces: BR1.2, BR3.5 to BR3.7, BR4.3, BR4.4; NFR4.1, NFR4.3, NFR17.8

### Step 8: Adapter, client for Ignav (implement, then test)
- [x] `adapters/out/http/IgnavClient` rewritten: fixed address, three fixed paths and header name; one call, no redirect, no retry; time limits of 3.7 s and 3.2 s around the whole call on a virtual thread, 1 s to connect; body cut at 5 MB and read one itinerary at a time; a success status marks the call as charged; error codes from a fixed list; none of our headers sent
- [x] Tests with WireMock: request fields for one way, round trip, passengers, cabin, country and agencies, valid against Ignav's specification; every status and code; malformed, cut-off, oversized and slow bodies; no answer, refused connection, no connection; redirect; connection closed once and exactly one request; no key in stand-in mode; an invented key only in a client built as real
- Traces: BR1.4, BR1.5, BR2.2 to BR2.5, BR3.6, BR3.7; NFR1.1, NFR1.4, NFR9.5, NFR11.2, NFR17.3, NFR17.8, NFR17.9

### Step 9: Adapter, web, settings and start (implement, then test)
- [x] The search controller and the new booking link controller, with validation of every field; problems built in one place
- [x] `config/IgnavProperties` with the switch as text and a text form that hides the key; `IGNAV_SEARCH_PATH` and `IGNAV_API_KEY_HEADER` removed; the time limits, the agency setting, virtual threads and the 5 s shutdown; a failure analyzer that names the variable
- [x] Tests: both operations against C2, each invalid field, start-up for every refused combination and with the removed settings present, health `UP` with Ignav down and no request sent, a running call finished at shutdown
- [x] ArchUnit: only the call mode creates the client's address and key, only the HTTP package uses Resilience4j and the HTTP client, and the existing layer rules
- Traces: BR2.1, BR4.5, WF3; NFR9.7, NFR9.9, NFR12.2, NFR13.2 to NFR13.4, NFR17.10

### Step 10: Adapter, logs, metrics and traces (implement, then test)
- [x] The line with the mode at start, one line for each call at its level, `skyroute.ignav.calls`, `skyroute.ignav.left.out` and the `ignav.call` span; the correlation ID and the trace carried to the thread of the call
- [x] Tests: names, labels and levels; marker key, token and link absent from logs, spans, metrics and answers, also after a `401` and a failed start; one trace with `correlation.id` on each span
- Traces: BR1.5, BR3.6; NFR9.3, NFR11.1 to NFR11.3, NFR11.5 to NFR11.7, NFR11.9, NFR11.10, NFR15.1, NFR15.2

### Step 11: search-service, press rules and use case, test first
- [x] Red: `PressOutcomeTest`: every end of a press has one answer, one claim state, one settlement and one measured result
- [x] Red: `RequestBookingLinkTest` with fake ports: known link before the quota; link already in the offer; no link and no token; unknown ID, gone search; place, then reservation, then call; each limit; no free place; Redis failing at each point; every state of another press, a claim that disappears, and the last look; `410` discards the search; an unexpected error still ends the claim
- [x] Red: `SearchFlightsTest` and `GetOfferTest`: the token kept, `bookingLinkOnRequest` shown only when it is stored and there is no link, the token never shown
- [x] Green: `domain/BookingToken`, `PressOutcome`; `application/RequestBookingLink`, `BookingLinksPort`, `StoredLink`, `LookupClaim`; `ProviderSearchPort` gains the lookup on the same call place; `StoredResult` gains `storingId` and `expiresAt`, and `StoredResultsPort` reports whether it stored
- Traces: BR1.6, BR5.1 to BR5.8, BR5.10; NFR4.4 to NFR4.6, NFR17.4, NFR17.7

### Step 12: search-service, claims and links in Redis, test first
- [x] Red (Redis container): 50 presses over two instances give one holder and one link for all; one call left with 25 searches and 25 presses at once makes one call; each state is read by a waiting press; a dead holder's claim ends; a late holder changes nothing of a newer search; only the same `storingId` is discarded; every entry has an expiry; the claim lives longer when the link time limit grows
- [x] Green: `adapters/out/redis/RedisBookingLinksAdapter` with `take-claim.lua` and `finish-claim.lua`
- [x] Stored link, key `search:link:v1:{provider}:{fingerprint}:{offer hash}`: `storingId`, `available`, `bookingLink`. Its expiry is that of its search. Claim, key `search:claim:v1:{provider}:{storingId}:{offer hash}`: `state`, `holder` and, for `NOT_STARTED`, the problem to answer (BR5.3)
- Traces: entities.md `StoredLink`, `LookupClaim`; BR5.2, BR5.3, BR5.6, BR5.10; NFR4.7, NFR4.9, NFR16.6, NFR16.7, NFR17.5, NFR17.6

### Step 13: search-service, stored searches (implement, then test)
- [x] `RedisStoredResultsAdapter`: key `search:v2:{provider}:{fingerprint}`; the value begins with `storingId` and its JSON gains `expiresAt` and, in each offer, `bookingToken`; `formatVersion` is 2; one read gives the search and its link
- [x] Tests: written and read, an entry of the old format ignored, the largest search of the design under 1 MB, a search that is not stored offers no link
- Traces: entities.md `StoredResult`; BR5.1, BR5.6; NFR2.1, NFR13.6, NFR16.3

### Step 14: search-service, call to the adapter (implement, then test)
- [x] `IgnavProviderClient`: the second operation with its own limit of 3.5 s, searches at 4 s, the 50 places shared; `realCall` read from a `502` of at most 16 KB; settings `PROVIDER_SEARCH_TIMEOUT_MS` and `PROVIDER_LINK_TIMEOUT_MS`
- [x] Tests: every row of "Settling a link lookup", unsafe link, both limits, 51st call, correlation ID on both operations, C2 contract
- Traces: BR1.6, BR5.5, BR5.7, BR5.8; NFR1.2, NFR1.5, NFR9.6, NFR11.2, NFR16.5, NFR17.4, NFR17.8

### Step 15: search-service, web and measurements (implement, then test)
- [x] The new operation in `OfferController`; `/problems/provider-paused`; the two metrics, the log line and the `booking.link` span; the new Redis operations in the failure metric
- [x] Tests: each status against C1; no token, link or offer ID in logs, spans or errors; a request with an unneeded body
- [x] Whole-service tests: a press after a search, a second press, both longest paths (4.8 s and 4.5 s, with a waiting press), Redis stopped and back, shutdown during a press
- Traces: BR5.4, BR5.7 to BR5.9; NFR1.3, NFR1.6, NFR4.8, NFR9.8 to NFR9.10, NFR11.4, NFR11.8, NFR11.11, NFR11.12, NFR13.4, NFR15.1 to NFR15.3

### Step 16: Gateway (implement, then test)
- [x] The `search-service` route takes its limit from `SEARCH_SERVICE_TIMEOUT_MS`, 5000 by default; the global limit stays at 4 s
- [x] Tests: an answer at 4.9 s passes, one after 5 s gives `504`; the new operation is routed; no offer ID in its span
- Traces: BR5.8; NFR1.7, NFR15.3

### Step 17: Compose and stand-in
- [x] `docker-compose.yml`: the settings of the infrastructure specification with their defaults; WireMock without its journal and with 75% of its memory for Java
- [x] `.env.example`: the names of the three Ignav settings, off and empty. The build edits only this example file
- [x] `wiremock/ignav/`: the answers of the infrastructure specification with Ignav's real paths; the old mapping and answer file removed; the adapter's tests load and validate these files
- Traces: WF4; NFR9.1, NFR9.11, NFR10.2, NFR12.4, NFR13.1, NFR16.1, NFR17.1

### Step 18: Scripts and CI
- [x] `scripts/require-stand-in.sh` and its test `scripts/test-require-stand-in.sh`
- [x] `scripts/verify.sh`: the 13 steps of `cicd-pipeline.md`
- [x] `scripts/measure-search.sh`: the new measurements and limits; the advice about real calls removed
- [x] `ci-provider-ignav.yml` (path pattern) and `e2e.yml` (the check's test)
- Traces: cicd-pipeline.md; NFR2.1 to NFR2.3, NFR16.1, NFR16.4, NFR17.11

### Step 19: Documentation
- [x] `providers/provider-ignav/README.md`: the switch, the key and where it goes, what each action costs, how to turn real calls on and off, the real-key demo, a refused start, changing a leaked key, Prometheus queries
- [x] `services/search-service/README.md`, `services/api-gateway/README.md` and `infra/docker-compose/README.md`: links and the shared counters, the clear command, new settings and time limits, the warning about `docker compose config`
- [x] `docs/02`, `docs/03`, `docs/04`, `docs/05`, `docs/08` and ADR 0007: only the lines this Unit changes. The project rules ask for this when a decision becomes final
- [x] Done by me and not by the developer, because they are records of earlier approvals: the corrections to the requirements, stories, `contract-summary.md` and `components.md` listed in the functional specification
- Traces: BR6.2; NFR13.5; functional-spec.md, Corrections to approved documents

### Step 20: Run everything and record it
- [x] Every command of `unit-test-instructions.md`, then `verify.sh` and `measure-search.sh` on the real stack with the stand-in
- [x] Search for the old time limits, paths and settings in code, tests and documentation; none is left outside the phase 0 and U2 history
- [x] `code-summary.md`, `source-manifest.json`, `traceability.json`. The real-key demo (WF5) is recorded there as pending
- Traces: B3 "Done when"; BR6.1

## Notes

- Every stored field comes from `entities.md` or BR5.3. Nothing is added to the data model beyond them.
- The "Book on Ignav" button is U4. Until then a press can be tried only through the API.
- Retries and the circuit breaker are phase 2 (F2-3) and are not built here.
- The real-key demo needs you and a key. It does not block the Unit.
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

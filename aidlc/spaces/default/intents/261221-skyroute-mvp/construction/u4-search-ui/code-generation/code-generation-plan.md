# Code Generation Plan - u4-search-ui

## Summary

- Builds: the search page and the results page with "Book on Ignav", in place of the skeleton check page; the content policy and cache rules of the web server; browser tests in Chromium and Firefox; first three spikes with their learning notes
- Touches: `frontend/`, `services/api-gateway/` (one trace rule), `scripts/verify.sh`, `ci-frontend.yml`, `e2e.yml`, `sonar-project.properties`, `docs/learning/`, `docs/02`, `docs/06` to `docs/08`, README files
- Tests: about 190 new or rewritten: about 160 component and unit tests, 25 browser tests (most run in both browsers), 3 gateway tests, plus the container check and one new step in `scripts/verify.sh`. No test calls Ignav or opens its site

## Inputs

This Unit's `functional-design/`, `nfr-requirements/`, `nfr-design/` and `infrastructure-design/`; `contracts/openapi/public-search.yaml`; `inception/refined-mockups/` (S1, S2, messages, theme, accessibility); `inception/user-stories/stories.md` (US2.1 to US2.6, page side); `inception/delivery-planning/bolt-plan.md` (B4); `docs/06`, `docs/08`, `docs/09`.

## Order of work

The team's Testing Contract is `custom`: for the frontend and for adapters each layer is implemented first and then tested, before moving on. This Unit has no domain logic of a service and none of the critical behaviors, so nothing here is test-first. The spikes come before everything and are not held to this order. The full contract is at the end of this file.

## Story-to-step traceability

| Story | Steps |
| --- | --- |
| US2.1 Pick airports by typing | 1, 5, 6, 8, 16 |
| US2.2 Search one-way and round-trip flights | 1, 4, 7, 8, 9, 16 |
| US2.3 Read results clearly | 4, 6, 9, 10, 11, 16 |
| US2.4 Buy on the provider's site, page side | 1, 6, 12, 16 |
| US2.5 See prices in my currency, page side | 4, 8, 11 |
| US2.6 Keep provider usage free, page side | 6, 10, 12, 15, 16 |

## Safety while building

- Nobody reads, prints or creates `infra/docker-compose/.env`. No command prints the resolved Compose settings.
- No step calls `ignav.com`. `IGNAV_REAL_API` stays `false` in every run of the stack, and each run starts with the mode check.
- The local stack is running. The build replaces only the containers `frontend` and `api-gateway` with new versions, and `verify.sh` stops and starts the adapter and Redis for a moment, as it always does. No volume is deleted.
- Chromium and Firefox for the tests are downloaded once from Playwright's own site, about 300 MB, to its usual folder in the user profile.

## Steps

### Step 1: Spikes and learning notes (before any production code)
- [x] Spike 1, Signal Forms: one form with rules between fields, errors only after leaving a field, messages from the API, Material fields, the date picker and our passenger picker
- [x] Spike 2, Vitest with Angular Testing Library: signals, a controlled clock, the autocomplete panel and announcements without a browser
- [x] Spike 3, Playwright on Compose: one press opens the tab and sends it to the link in both browsers, the test answers in place of the provider's site, Material works under the content policy, and how long the run adds to `e2e.yml`
- [x] Run each one for real in a throwaway folder `.spikes/`, which is removed at the end of this step and never committed
- [x] Write `docs/learning/phase-1-signal-forms.md`, `phase-1-vitest-and-testing-library.md` and `phase-1-playwright-on-compose.md`: what it is, why it is used here, how it is implemented, how it is tested, and a "Spike" section with what was run and its real outcome
- [x] **Stop rule**: if an outcome contradicts the design, or the end-to-end job would pass 17 minutes, the build stops and you decide before any production code is written
- Traces: project correction (learning plan); tech-stack-decisions.md, Spikes

### Step 2: Packages, settings and test runner
- [x] `frontend/package.json` and lock file: `@playwright/test`, `@axe-core/playwright` (development) and `@fontsource-variable/roboto-flex`, at the versions of tech-stack-decisions.md
- [x] `angular.json`: warning at 700 kB, error at 1 MB as today, styles not copied into `index.html`
- [x] `eslint.config.js`: prefix `sr` beside `app`; `innerHTML` and `bypassSecurityTrust...` forbidden; `e2e/` included. Prettier also covers `e2e/`
- [x] `tsconfig.e2e.json`, `.dockerignore`, `.gitignore`
- [x] Run command 1 of `unit-test-instructions.md` once and confirm that the existing tests pass
- Traces: NFR1.6, NFR9.5, NFR9.6, NFR10.2, NFR12.3; Testing Contract runner step

### Step 3: Theme, font and icons
- [x] The approved SkyRoute theme in light and dark, Roboto Flex with Latin letters and weight only, the type scale and the tokens
- [x] `shared/icon`: the few drawings used, in the template of one component; `public/licenses/` with both license texts and what each covers
- [x] Tests: each icon is hidden from screen readers; an unknown name is a compile error
- Traces: design-system-mapping.md; NFR1.5, NFR1.8, NFR9.6; security-design.md, Supply chain

### Step 4: Search rules, address and formats (plain functions)
- [x] `shared/search/`: the search types of the contract, rules R1 to R3, calendar dates with no time zone, reading of typed dates, the search address in both directions (R4)
- [x] `shared/format/`: `srDate`, `srTime`, `srDuration`, `srMoney`, day mark, stops, travelers, provider names; `TODAY` moves here
- [x] Tests: each limit and one past it, 330 days on both sides of the UTC date line, dates that do not exist, "03/04/2027", every wrong or repeated parameter, address to search and back, money with no floating point, COP with a fraction
- [x] Coverage limits in `vitest.config.ts`: 70% overall, 80% for these two folders
- Traces: R1 to R4, Card content; AC2.2.2, AC2.2.3, AC2.5.1; NFR9.7, NFR12.2

### Step 5: Calls and traces
- [x] `core/api-client.ts`: a read call; the refused fields of a `400`; nothing else changes
- [x] `core/telemetry.service.ts`: the offer ID is shown as `{offerId}` in the name and address of a span
- [x] Tests: correlation ID on both calls, 10 s limit, one request after each kind of failure, refused fields, no offer ID and no typed text in any span value, tracing that fails
- Traces: NFR1.3, NFR11.1 to NFR11.3, NFR15.2, NFR17.1

### Step 6: Page services
- [x] `AirportsService`, `SearchService`: every answer becomes one of the fixed outcomes; answers are checked before use, and an offer that fails the check is left out
- [x] `BookingLinkService`, `WaitingTab`, the link check and the offer ID check: they own each lookup until it ends
- [x] Tests: every row of the WF4 and WF6 answer tables, an answer that cannot be read and its reference, blocked and closed tab, `http`, `javascript:` and credentials in a link, wrong offer IDs with no call made, two lookups at once, a lookup whose card is gone, answers valid against the contract
- Traces: WF4, WF6; AC2.4.1 to AC2.4.3, AC2.6.5; NFR9.8 to NFR9.11, NFR13.2, NFR17.1

### Step 7: Small shared components
- [x] `Notice` with icon, text, one action and reference; the live region of a page; `FallbackPage` with the router's error handling
- [x] Tests: text always beside the icon, reference only when given, one announcement each, a page part that does not load keeps the address
- Traces: R6; performance-design.md, Failures; NFR11.2, NFR14.3, NFR14.5

### Step 8: Search form
- [x] `AirportField`, `SwapButton`, `TravelDates` with its own date adapter, `TripTypeField`, `CabinField`, `CurrencyField`, `PassengerPicker` and `PassengerPanel` (dialog, or bottom sheet on mobile), `SearchForm`
- [x] Tests: the WF1 tables, late and wrong-order answers, Tab right after "BOG", swap, one-way and back, R3 at each step with the rule as text, order of focus on submit, a press while an airport is being settled, focus kept on a button that becomes disabled
- Traces: WF1, WF2; Form validation; AC2.1.1 to AC2.1.5, AC2.2.2 to AC2.2.4; NFR1.4, NFR14.2, NFR14.3

### Step 9: Search page and routes
- [x] `SearchPage` with WF3; routes `/` and `/results` loaded on their own, with the background load; `skeleton-check/` and its tests removed
- [x] Tests: each case of WF3, M31 to M33, refused fields used once and gone after a reload, focus on opening
- Traces: WF3, R5; AC2.2.1; NFR1.6, NFR15.1

### Step 10: Results page, search and states
- [x] `ResultsPage`, `SearchSummary`, `ResultsStatus`, `LoadingCards`: one search at a time, the 2 s message, the outcomes of WF4
- [x] Tests: every state, "Try again", leaving the page, a new search that drops the old answer, `400` opening the search page, `data-testid` on what the browser tests press
- Traces: WF4; AC2.3.3 to AC2.3.5, AC2.6.5; NFR1.3, NFR13.2, NFR17.1

### Step 11: Offer cards
- [x] `OfferList`, `OfferCard`, `SliceRow`, `PriceBlock`, "Show more", the "Sandbox" label
- [x] Tests: one way and round trip, joined airlines, day marks, no airline name, "approx.", 20, 21 and 200 offers with only the shown cards in the page, focus on the first new card
- Traces: WF5, Card content; AC2.3.1, AC2.3.2, AC2.5.1, AC2.5.2; NFR1.2, NFR14.5

### Step 12: Booking button
- [x] `BookingAction` with the states of the design
- [x] Tests: each state and message, a press while one runs, "Search again", focus after the tab closes, the name "Book on Ignav, opens in a new tab"
- Traces: WF6; AC2.4.1 to AC2.4.3; NFR17.1

### Step 13: Web server and container
- [x] `docker/docker-entrypoint.sh`: the list of allowed characters, `headers.conf` with the content policy; `docker/nginx.conf`: compression, cache rules, `404` for missing files, headers in every block
- [x] `scripts/check-container.sh` and `scripts/check-index.mjs`, run on the real image and build
- Traces: NFR1.7, NFR9.1 to NFR9.5, NFR9.13, NFR16.1; infrastructure-specification.md

### Step 14: Gateway traces
- [x] The rule that hides offer IDs also cuts the query of `/api/v1/airports`, in the server span and the client span
- [x] Tests: a marker text in the query is in no value of any span and still reaches `search-service`; the offer ID stays hidden; other addresses do not change
- Traces: NFR15.2; security-design.md, Traces

### Step 15: Start check of the browser tests
- [x] `playwright.config.ts` and the start step: Git Bash on Windows, `require_stand_in` with its PASS line, 30 s
- [x] The `start-check` test with a false `docker`: on, unreadable, off, and a script that prints nothing
- [x] The filter of addresses, the answer in place of the provider's site, and the check of the browser console
- Traces: NFR9.12, NFR15.3, NFR17.2; security-design.md, Tests never leave the machine

### Step 16: Browser tests
- [x] Both browsers: search from the empty form, by mouse and by keyboard alone; cards; "Show more"; reload; "Change search" and Back; "Book on Ignav" in a new tab that cannot see SkyRoute and gets no referrer; "Link unavailable"; no flights; a shared address with a mistake; each failure of the API, answered by the test
- [x] Chromium: axe on five page states in light and dark, 320 px, nothing blocked by the content policy, bytes of the first opening, time to 20 cards and of "Show more" with 200 offers
- Traces: Tests table of functional-spec.md; AC2.1.1, AC2.2.1, AC2.2.4, AC2.3.1, AC2.3.2, AC2.3.5, AC2.4.1, AC2.4.3; NFR1.1, NFR1.2, NFR1.5, NFR1.8, NFR9.1, NFR9.10, NFR9.11, NFR12.1, NFR14.1, NFR14.2, NFR14.4

### Step 17: Scripts and CI
- [x] `scripts/verify.sh`: the marker text in the traces, and its text about the skeleton page
- [x] `ci-frontend.yml`: Trivy on the lock file, the check of `index.html`, the container check, types of `e2e/`; the axe step names the search page
- [x] `e2e.yml`: Node, cached browsers, the start check, Playwright, reports kept 7 days on failure
- [x] `sonar-project.properties`: `frontend/e2e` as tests. The `sonar.yml` change made at the start of this Unit stays as it is
- Traces: cicd-pipeline.md; NFR10.1, NFR12.3, NFR12.4

### Step 18: Documentation
- [x] `frontend/README.md`: the pages, settings, a refused start, headers, tests, browsers checked and that Safari is not, from a reference to its trace
- [x] `infra/docker-compose/README.md` and `services/api-gateway/README.md`: only the lines this Unit changes
- [x] `docs/02`, `docs/06`, `docs/07` (the stories finished here) and `docs/08`: only the lines this Unit changes. The project rules ask for this when a decision becomes final
- Traces: NFR13.1; infrastructure-specification.md, Documentation

### Step 19: Run everything and record it
- [x] Every command of `unit-test-instructions.md` on the real stack with the stand-in
- [x] Screenshots of both pages in light, dark and mobile, kept outside the repository, for the pull request
- [x] Search for what is left of the skeleton page in code, tests and documentation; nothing outside the phase 0 history
- [x] `code-summary.md`, `source-manifest.json`, `traceability.json`
- Traces: B4 "Done when"

## Notes

- No contract, database, stored value or event changes. Nothing is added to a data model.
- Checks by hand that stay for the phase 1 review: NVDA, 200% zoom, grayscale.
- The real-key demo of U3 needs you and a key. It does not block this Unit.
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

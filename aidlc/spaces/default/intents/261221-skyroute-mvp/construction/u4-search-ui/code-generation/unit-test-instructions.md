# Unit Test Instructions - u4-search-ui

Strategy: Standard (5 to 8 tests per component, plus tests at key boundaries), with the mvp floor and the team's `custom` Testing Contract: in the frontend and the gateway each layer is written first and tested right after.

## Framework setup

| Area | Tools | Needs |
| --- | --- | --- |
| Functions, services, components | Vitest, Angular Testing Library, jsdom | `npm ci` in `frontend/` |
| Browser tests | Playwright in Chromium and Firefox, axe | The local stack running with the stand-in; browsers installed once |
| Gateway | JUnit 5, Spring Boot Test, WireMock in the test process | Nothing |
| Container of the frontend | `check-container.sh` | Docker running |

Vitest and the gateway's runner exist since phase 0, so commands 1 and 2 can run before the first new test is written. Playwright is set up in the plan's step 15.

## How to run this Unit's tests

From the repository root. Commands 1 and 2 do not depend on each other and can run at the same time.

1. The frontend, all of it, because this Unit owns the whole module:
   `npm --prefix frontend run test -- --run`
2. The gateway classes this Unit changes:
   `services/api-gateway/mvnw -f services/api-gateway/pom.xml test -Dtest='GatewaySearchRoutesIntegrationTest,OfferPathTest'`

Coverage, lint and build, kept separate:

3. `npm --prefix frontend run test:coverage`
4. `npm --prefix frontend run lint`
5. `npm --prefix frontend run format:check`
6. `npm --prefix frontend run build`
7. `node frontend/scripts/check-index.mjs`
8. `services/api-gateway/mvnw -f services/api-gateway/pom.xml spotless:check verify`

The container, the stack and the browsers:

9. `docker build -t skyroute/frontend:check frontend`
10. `bash frontend/scripts/check-container.sh skyroute/frontend:check`
11. `npm --prefix frontend run e2e:check-start`
12. `bash scripts/verify.sh`
13. `npm --prefix frontend run e2e`

Command 13 needs the stack that command 12 leaves running, and once before it `npm --prefix frontend exec -- playwright install chromium firefox`.

## Expected coverage targets

- At least 70% of the frontend's lines, and at least 80% of the search rules, the address and the formats, checked by command 3.
- At least 80% of the gateway's `domain` and 70% of the service, as today, checked by command 8.
- The mvp floor of 80% is a project-wide floor; Build and Test checks it on the full suite.
- A run that fails only on a coverage limit, with every test passing, is recorded as that and not as a failed test. No limit is lowered.

## Expected tests per component

| Component | Kind | About |
| --- | --- | --- |
| Search rules, dates, address | functions | 38 |
| Formats | functions | 20 |
| ApiClient and traces | service | 12 new |
| Airports, Search, Booking link, waiting tab, checks | service | 30 |
| Notice, icon, fallback page | component | 9 |
| Search form and its fields | component | 28 |
| Search page | component | 9 |
| Results page and states | component | 13 |
| Cards and booking button | component | 18 |
| Browser tests | Playwright | 25 |
| Gateway traces | integration and unit | 3 |

## Mocking and stubbing

- **No test calls Ignav or opens its site.** The browser tests stop before the first page when real calls are on or the mode cannot be read.
- Component tests replace the page's services with small fakes that give outcomes. Service tests answer HTTP with Angular's own test client.
- Example answers in tests are checked against `contracts/openapi/public-search.yaml`.
- Browser tests use the real stack. Only the provider's site and the failures of the API are answered by the test.
- `window.open` is replaced in service tests by a fake tab; the real one is tested in both browsers.

## Time

- The 250 ms, 2 s and 10 s limits are tested with a controlled clock, never by waiting.
- Today is always replaced in Vitest. Browser tests use dates counted from the real day.
- Measured times in Playwright are the middle of three, and run alone after the other tests.

## Test data

- BOG to MAD, 30 days ahead, 14 days, 1 adult, ECONOMY, USD; variations change one field at a time.
- BOG to GRU gives 200 offers and BOG to EZE none, from the stand-in's files.
- Offers, prices and links in component tests are invented. Links use `example.com`.
- A typed marker text and an offer ID with a marker prove that neither reaches a trace.

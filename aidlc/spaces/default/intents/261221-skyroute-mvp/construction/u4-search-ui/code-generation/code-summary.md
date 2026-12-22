# Code Summary - u4-search-ui

Plan: `code-generation-plan.md` (approved; all 19 steps done). Test instructions: `unit-test-instructions.md`.

**Not proven yet**: the changed workflows, both Trivy scans and SonarCloud run only on GitHub, with the pull request. The length of `e2e.yml` is an estimate, about 14 of 20 minutes.

## Spikes (run before any production code)

| Spike | Outcome | Contradicts the design |
| --- | --- | --- |
| Signal Forms | One form holds rules between fields, late errors and messages from the API, with Material fields and our own passenger picker. A date adapter must return an invalid object, not `null`, for a text it cannot read | No |
| Vitest with Angular Testing Library | Signals, a controlled clock, the suggestions panel and announcements are tested without a browser, 11 tests in 4.7 s | No |
| Playwright on Compose | One press opens the tab and sends it to the link in both browsers, the test answers for the provider's site, and Material works under the content policy. 9 tests in 11.1 s, browser download 25 s | No |

Notes: `docs/learning/phase-1-signal-forms.md`, `phase-1-vitest-and-testing-library.md`, `phase-1-playwright-on-compose.md`. The spike code was removed.

## Files created, changed and removed

| Area | Paths |
| --- | --- |
| Pages | `frontend/src/app/search/`, `results/`, `shared/`; routes and app settings; `skeleton-check/` removed |
| Calls and traces | `frontend/src/app/core/api-client.ts`, `telemetry.service.ts` |
| Look | `frontend/src/styles.scss`, `_theme-colors.scss`, `public/licenses/` |
| Test helpers | `frontend/src/testing/` |
| Browser tests | `frontend/e2e/`, `playwright.config.ts`, `tsconfig.e2e.json` |
| Web server | `frontend/docker/`, `scripts/check-container.sh`, `scripts/check-index.mjs` |
| Settings | `frontend/package.json` and lock file, `angular.json`, `eslint.config.js`, `vitest.config.ts`, `.dockerignore`, `.gitignore` |
| Gateway | `OfferPath`, `CorrelationTelemetryConfiguration`, their tests, README |
| Scripts and CI | `scripts/verify.sh`, `ci-frontend.yml`, `e2e.yml`, `sonar-project.properties` |
| Documentation | `docs/02`, `docs/06`, `docs/07`, `docs/08`, three learning notes, README of the frontend and of Compose |

`source-manifest.json` lists every path. The change to `sonar.yml` was made before this step, at the owner's request, and goes in the same pull request.

## Key implementation decisions

- Every answer of the API becomes one of a fixed set of outcomes in a page service; the pages never see a status code.
- `BookingLinkService` owns each lookup and its tab. After a new search, a late answer still moves its tab but shows nothing on the new cards.
- One function checks every provider link, and one gives the address of the link call or nothing.
- The start script of the container writes `config.json` and all security headers from the same two checked addresses.
- The start check of the browser tests needs the PASS line of `require_stand_in`, so a script that does nothing cannot let them start.

## Test results

Run on 2026-12-22 on the local stack with real Ignav calls off.

| Command | Result |
| --- | --- |
| Frontend tests with coverage | 346 passed. Lines 97.24%, branches 96.57%, functions 92.98% |
| Lint, formatting | Clean |
| Build | Start files 470 kB (limit 1 MB), 118 kB compressed |
| Check of `index.html`, container check | Passed |
| Gateway, whole service | 71 passed, coverage limits met |
| Start check of the browser tests | 5 passed |
| `scripts/verify.sh` | All checks passed. Frontend at 4.3 of 64 MB |
| Browser tests | 52 passed: 29 Chromium, 21 Firefox, 2 measurements, in 39 s |

| Measurement | Result | Limit |
| --- | --- | --- |
| First opening | 293 kB | 500 kB |
| 20 cards of 200 offers | 30 ms | 1 s |
| "Show more" | 44 ms | 200 ms |

Coverage, lint, the changed gateway classes and the browser tests were run a second time, separately from the build, with the same results. After the corrections below, the frontend tests, lint, build, container check, browser tests and `scripts/verify.sh` ran again and passed.

## Corrected after the review

| Point | Correction |
| --- | --- |
| R-01: after a swap, a field showed the message about the text of the other one | The answer to a text moves with it (`AirportField.swapSuggestions`). Two tests |
| R-02: Back to an empty form showed errors at once | The form is reset when its address changes, and so is what an airport field knew. Two tests |
| Found while correcting: a press still waiting for an airport went on with the values of a new address | The press is dropped. One test |

## Not executed in this stage

| What | Reason |
| --- | --- |
| The changed workflows, Trivy, SonarCloud | They need the pull request. `npm audit` found no problem in the packages the app ships |
| NVDA, 200% zoom, grayscale | By hand, at the phase 1 review |
| Search with the real Ignav | Needs the owner's key; part of the phase 1 demo |

## Deviations from the plan and design

- There are 346 frontend tests, not about 160, mostly because each row of a table counts as one.
- Refused fields travel inside the running app and not in the page's history entry. Nothing is left after a reload, which is stricter than NFR15.1.
- `SearchForm` has one `start` input in place of `initial` and `refused`.
- M1 and M2 are announced by the hint of the field, not a second time by the page.
- The file name pattern for the one-year cache accepts small letters, `_` and `-`, because Angular's names have them.
- The browser test of a refused airport answers in place of the API: the browser writes a console error for a real `400`, and the tests fail on those.
- No browser test tries to run a forbidden script, for the same reason. The policy is checked in the header, and the tests prove that nothing the pages need is blocked.
- `actions/cache` is new in the workflows, for the browsers.

## Settled after the approval

The owner asked for these three in the same pull request:

1. The gateway keeps typed airport text out of its log too. `OfferErrorWebFilter` now also covers airports, so a failed route is answered and logged by the gateway itself, without the address. One test searches the log for a marker text; it failed before the change.
2. F1-1 to F1-4 are ticked in `docs/07`; they were built in U2 and U3.
3. The status in the root README says that phase 1 is built and that its demo and review come next.

# Phase 1 - Playwright on the Compose stack

## What it is

Playwright drives real browsers from a test. It waits by itself until an element can be used, it can answer a request in place of a server, and when a test fails it keeps a *trace*: a recording of each step that can be opened later.

## Why SkyRoute uses it

Some things exist only in a real browser and with every service running: a new tab opened by a press, the content policy, the referrer, the keyboard and the layout. The team's rules also ask for the critical flows to be tested from the page to the provider adapter.

## How it is implemented here

- The tests are in `frontend/e2e/` and use the stack that is already running at `http://localhost:4200`.
- Before the first page, a start step loads `scripts/require-stand-in.sh` and stops everything unless it prints that real Ignav calls are off.
- Every request passes a filter. The frontend and the two addresses of its `config.json` are allowed, the provider's site is answered by the test, and any other address fails the test.
- Failures of the API are answered by the test. Everything else comes from the real services.
- The booking tab is opened inside the press, its `opener` is cut at once, and `location.replace` sends it to the link later.
- Two tests run at once and a failed test is not repeated.

## How it is tested

`npm run e2e:check-start` proves with a false `docker` that the start step stops when it should. `npm run e2e` runs the browser tests.

## Spike

The spike asks whether one press can open a tab and fill it later in both browsers, whether the test can answer for the provider's site, whether Material works under the content policy, and how much time the run adds to `e2e.yml`.

### Outcome (run 2026-12-22)

Playwright 1.66.1 with Chromium 161 and Firefox 162, the page served by nginx 1.30.9 with the planned content policy, 4 tests in each browser.

| Question | Result |
| --- | --- |
| Tab opened by the press and sent to the link 600 ms later | Works in both |
| The new tab sees SkyRoute | No: `window.opener` is `null` and the referrer is empty |
| Tab closed by the traveler | Noticed through `closed` |
| The test answers for `www.example.com`, also in the new tab | Works when the route is set on the browser context |
| Autocomplete, select, date picker, overlay and font under the policy | Work; no message in the console, no axe problem |
| Search on the running stack | 2 offers |

| Time | Measured on the development computer |
| --- | --- |
| Start step | 1.2 s |
| 9 tests, two at a time | 11 s |
| Download of both browsers | 25 s, 1.4 GB unpacked |
| Install of the npm packages | 27 s |

- `e2e.yml` was estimated at about 10 minutes before this Unit. Packages, browsers with their system libraries and the tests add about 4, so about 14 minutes is expected, under the limit of 20. This is an estimate until the first run in CI.
- On Windows `bash` can be the one of WSL. The start step finds Git Bash from the place of `git`.
- `style-src` needs `'unsafe-inline'` because Angular and Material add styles while the page runs. Scripts do not need it.

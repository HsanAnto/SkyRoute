# Security Requirements - u4-search-ui

Inputs: `construction/u4-search-ui/functional-design/functional-spec.md` (WF3, WF6, R4 to R9), `inception/requirements-analysis/requirements.md` (NFR9 to NFR11, NFR15), `inception/contract-design/contract-summary.md` (C1, C8), project Forbidden and Mandated rules, `nfr-requirements-questions.md`.

## Scope

There is still no login, personal data or payment. The pages show texts that come from outside (airport and airline names, and whatever is in a shared address) and send the traveler to an address chosen by a third party. The risks are a text that runs as code, a page that gets hold of the SkyRoute tab, and details that leak through traces or addresses.

## What the browser may do

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.1 | The web server sends a content policy with every page: scripts only from the frontend's own address, with none written inside the page; connections only to the frontend, the configured gateway and the configured Collector; images and fonts only from the frontend; no plug-ins, no frames, no forms sent to an address, no change of the page's base address, and no other site may frame SkyRoute | Header check on the container; Playwright fails on any policy violation in the browser console |
| NFR9.2 | Styles inside the page stay allowed, because Angular Material adds its own. This is the only exception | Review of the policy |
| NFR9.3 | The gateway and Collector addresses in the policy are the ones the container writes to `config.json`, so they cannot disagree. The policy uses only their origin. An accepted address is `http` or `https`, a host of letters, digits, dots and hyphens, an optional port, and an optional path of letters, digits, `/`, `.`, `_` and `-`. Any other value stops the container with a message | Container started with valid and different values, and with `;`, `'`, `$`, a space, a tab, a line break, credentials and no host |
| NFR9.4 | Every answer carries `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer` and `X-Frame-Options: DENY`. The last two are missing on `config.json` today and are added. A missing script, style, font or image answers `404`, not the page | Header check on the container for a page, a script, `config.json` and a missing file |
| NFR9.5 | The build puts no script inside `index.html`. Today it adds a small one that loads the styles, and the policy would block it | Check of the built `index.html` in `ci-frontend.yml` |

## Texts and addresses from outside

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.6 | Airport, city and airline names, codes, prices and typed text are shown as plain text. The code never turns text into page content and never switches off Angular's own protection | Component test with markup in each field; ESLint and review |
| NFR9.7 | Search details from the address are checked against R1 to R4 before they are used, and a value that fails is not shown back, except an airport code of 3 letters | Unit tests with missing, repeated, very long and markup values |
| NFR9.8 | An offer ID is used in an address only when it has 1 to 512 letters, digits, `_` or `-`, which is what `search-service` makes. With any other ID no call is made and the offer counts as having no link. Encoding alone is not enough: browsers read `%2E%2E` as the parent folder | Unit test with `..`, `/`, `?`, `%`, an empty and a too long ID; contract test with a real ID |

## Leaving to a provider

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.9 | A link is opened or shown only when it is a complete `https` address with no user name or password. Any other value counts as "Link unavailable" | Unit tests with `http:`, `javascript:`, `data:`, `//host`, credentials and text that is not an address |
| NFR9.10 | The provider's page cannot reach the SkyRoute tab: the tab's link back is cut before it leaves for the provider, and a direct link opens with the same protection | Playwright: `window.opener` is empty on the page that opens, in Chromium and Firefox |
| NFR9.11 | The provider does not learn the SkyRoute address, which holds the search | Playwright: the request to the provider has no `Referer` header |
| NFR9.12 | The tests never open a real provider site. Playwright answers in its place, and any other outside address fails the test | Playwright configuration; review |

## Data and secrets

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.13 | The frontend holds no key or secret. `config.json` has only the two public addresses | `gitleaks`; review |
| NFR15.1 | The pages keep nothing in the browser: no cookies, local storage, session storage or database. The search lives in the address only | Playwright checks that all of them are empty at the end of the flow. Refused fields handed between pages (WF3) stay in the page's history entry and hold no personal data |
| NFR15.2 | Traces never contain a booking link, an offer ID or typed text. The link call appears as `/api/v1/offers/{offerId}/booking-link`, in its name and in its address, and the airport query is left out of the page's traces, as today, and of the gateway's, where it is recorded today | Unit tests of the trace service; gateway test that searches its spans for a marker text; `scripts/verify.sh` looks for the marker in Jaeger |
| NFR15.3 | The page writes no search details, links or answers to the browser console | Review; Playwright fails on console errors |

## Tracing

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR11.1 | Every call of the pages, airports and links included, sends a new `X-Correlation-Id` and appears in the same trace as the services | Component tests; `scripts/verify.sh` for a search |
| NFR11.2 | The reference shown under an error is the correlation ID of the call that failed, so it finds its trace in Jaeger | Component tests for M11, M33 and M36 to M38 |
| NFR11.3 | The pages work the same when the Collector is down | Existing test of the trace service |

## Supply chain

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR10.1 | No critical finding with a fix in the frontend image or in the packages the app ships | Trivy in `ci-frontend.yml` on the image, as today, and on `package-lock.json`, which is new: the image holds only the built files, so its scan does not see the packages. Either one fails the build. Dependabot also reports |
| NFR10.2 | New packages are fixed in `package-lock.json`. Playwright and axe are development packages and never reach the image | Review of the lock file and the image contents |

## Threats considered

| Threat | Control |
| --- | --- |
| A provider's text contains markup or a script | NFR9.6, and NFR9.1 as a second barrier |
| A shared SkyRoute address carries harmful content | NFR9.7 |
| A link that runs code or goes to an unsafe address | NFR9.9, after the checks of U3 |
| The provider's page changes the SkyRoute tab to a false one | NFR9.10 |
| Another site shows SkyRoute inside its own page to steal presses | NFR9.1, NFR9.4 |
| A shared address, once opened, spends a provider call | Accepted: opening it is a search. Stored results and the daily limits bound the calls (U2, U3) |
| A changed package adds harmful code | NFR10.1, NFR10.2, and NFR9.1 limits where it could send data |

There are no compliance obligations: no personal or payment data. The font (SIL Open Font License) and the icons (Apache 2.0) are open source; both license texts are in the repository and are served with the app.

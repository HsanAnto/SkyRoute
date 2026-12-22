# NFR Design - u4-search-ui - Questions

Inputs read: `construction/u4-search-ui/nfr-requirements/` (all files and the review), `construction/u4-search-ui/functional-design/` (all files), `inception/contract-design/contract-summary.md`, the current frontend (`angular.json`, `docker/nginx.conf`, `docker/docker-entrypoint.sh`, the trace service), the trace settings of `api-gateway`, `ci-frontend.yml`, `e2e.yml`, and `scripts/verify.sh`.

Already settled and not asked again: Signal Forms, Playwright in Chromium and Firefox, axe inside those tests, a content policy with an exception for styles only, compression in nginx, 500 kB for the first opening, no storage in the browser, no automatic retry.

## Q1. [Architect] Text typed in an airport field, in the traces of the gateway

The page leaves the typed text out of its own traces. The gateway does not: its trace keeps the whole address, for example `/api/v1/airports?query=bogo`. I checked it in Jaeger on the local stack. The requirement (NFR15.2) says that traces never contain typed text. It is not personal data in normal use, but a traveler can type anything.

A. Remove it in the gateway as part of this Unit. One small rule beside the one that already hides offer IDs, with its test. `ci-api-gateway.yml` runs in this pull request
B. Limit the requirement to the page's own traces and accept the text in the gateway's. No backend change, and the text helps when looking into a wrong suggestion
X. Other (please specify)

[Answer]: A. Remove it in the gateway as part of this Unit. One small rule beside the one that already hides offer IDs, with its test. `ci-api-gateway.yml` runs in this pull request

## Q2. [Architect] The seven smaller points of the review

The review passed the requirements. The seven points: which characters a configured address may have; two security headers missing on `config.json`, and missing files answered with the page instead of "not found"; an offer ID of `..`; the license texts of the font and icons; no check that blocks a critical problem in an npm package; two missing rules in the content policy and how icons are included; and no check that status is never shown by color alone.

A. Correct all seven in the requirements now and design them here
B. Leave the requirements as they are and only cover the points in this design
X. Other (please specify)

[Answer]: A. Correct all seven in the requirements now and design them here

## Ambiguity check

- Q1: only the gateway needs the change. The spans of `search-service` do not hold the text (checked in Jaeger).
- Q1: the gateway keeps the rest of the address, so a slow airport request can still be found.
- Q2: the seven corrections are in `security-requirements.md` and `performance-requirements.md`; one line of `frontend-components.md` follows the new rule on offer IDs.
- No contradictions between the answers.

## Consolidated Summary Confirmation

- Gateway: its traces show `/api/v1/airports` without the typed text. `verify.sh` searches for a marker text and looks for it in Jaeger (Q1).
- Requirements: the seven points are corrected (Q2).
- Loading: the search page and the results page are separate parts, each loaded when it is opened. The results part loads in the background once the search page is idle, so pressing "Search flights" does not wait for it.
- Long lists: all offers stay in memory and only the cards shown are in the page. There is no virtual scrolling, because "Show more" already limits the list.
- Web server: nginx compresses text files, keeps files with a hash for a year, answers "not found" for missing files, and sends the content policy with every answer.
- Content policy: written when the container starts, from the same two addresses as `config.json`. An address with unexpected characters stops the container.
- Icons: a small component holds the few drawings directly in the app, so Angular's protection is never switched off.
- New tab: opened in the press, its way back to SkyRoute is cut at once, and it goes only to a link that passed the check.
- One owner for each running request: a new search drops the answer of the old one, and a link lookup ends by itself even when its card is gone.
- Failures: each answer of the API leads to one of a fixed set of outcomes; anything unknown becomes "could not reach" or "could not get the link". Never a blank page, never a retry.
- CI: `ci-frontend.yml` also scans `package-lock.json` with Trivy. `e2e.yml` runs Playwright after `verify.sh`, on the same stack.
- Playwright tests live in `frontend/e2e/`. They check first that real calls are off, answer in place of the provider's site, and block every other outside address.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

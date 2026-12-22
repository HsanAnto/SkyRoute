## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T21:03:00Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | frontend/src/app/search/search-form/airport-field.ts > `suggestions`, `hint`; frontend/src/app/search/search-form/search-form.ts > `swap()` | Swapping From and To moves the values but not each field's suggestion state. Reproduced in Chromium on the local stack: choose Madrid in To, type "zzzz" in From, press Tab, press Swap. From then shows "Madrid (MAD)" with "No airports match 'zzzz'." under it, and To shows "zzzz" without that text. The same state also keeps the "suggestions unavailable" hint and the old option list with the wrong field. No test covers a swap after a hint. | Drop or move a field's suggestion state when its value is replaced from outside (swap, or a new start of the form), for example by using the suggestions only while their text matches the field's text. Add a test that swaps after "no match". | New |
| R-02 | Minor | frontend/src/app/search/search-form/search-form.ts > `SearchForm`, `start` input on a page that is reused | When the address of an open search page changes, the form values are replaced but the "touched" marks and field states stay. Reproduced: fill the form, let the search get a 400 naming `destination` (answered by a browser route), then press Back. The address is `/`, both airport fields are empty, and both already show "Choose an airport from the list." although the traveler did nothing on this form. A fresh form should show no message (functional-spec.md, WF3 and WF2 step 5). | Reset the form's touched state and the airport fields' own state when `start` changes, or create the form anew for each address. Add a test that goes Back from the refused form to `/`. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `npm --prefix frontend run test -- --run` | PASS: 341 tests in 24 files | Matches code-summary.md |
| `npm --prefix frontend run test:coverage -- --run` | PASS: lines 97.2%, branches 96.54%, functions 92.92% | Matches code-summary.md; above the floors |
| `npm --prefix frontend run lint`, `format:check` | PASS | Clean |
| `npm --prefix frontend run build`; `node frontend/scripts/check-index.mjs` | PASS: start files 470.10 kB, 117.58 kB compressed; no code inside `index.html` | Under the 1 MB limit |
| `npm --prefix frontend run e2e:check-start` | PASS: 5 tests | The start check stops with real calls on or unreadable, and with a script that says nothing |
| `npm --prefix frontend run e2e:types` | PASS | |
| `npm --prefix frontend run e2e` (running local stack) | PASS: 52 tests in 40.6 s; first opening 292,893 bytes; 20 cards about 35 ms, 20 more about 40 ms | Within the limits |
| `docker build` of `skyroute/frontend:review`; `bash frontend/scripts/check-container.sh` | PASS; the image was removed afterwards | Headers, cache rules, compression and refused addresses hold on the finished image |
| `mvnw test -Dtest='GatewaySearchRoutesIntegrationTest,OfferPathTest'` | PASS: 17 and 8 tests, no failures (surefire reports) | The ERROR lines in the output come from failure-path tests. The whole-service count of 71 was not run again |
| `aidlc engine sensor-traceability` | PASS: no gaps, no orphans | |
| `git ls-remote` for `actions/cache` v6 and `actions/upload-artifact` v7 | Both tags exist | |
| `scripts/verify.sh` | Not run (excluded for this review) | The new typed-text step and the order verify.sh then browser tests were read, not executed |
| Changed workflows, Trivy, SonarCloud | Not run (they need GitHub) | Read only; no defect found in paths, working folders or script calls |

### Summary

The code holds up against the workflow tables, the link and offer ID checks, the date limits, the container rules and the test start check, and every command that could be run here passes. Two defects in how field state survives a swap or a changed address show wrong messages on the search page; both were reproduced, neither blocks the work, and both are worth fixing before the pull request.

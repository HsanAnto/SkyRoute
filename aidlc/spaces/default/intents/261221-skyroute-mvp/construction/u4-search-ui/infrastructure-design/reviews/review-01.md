## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T19:42:43Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Container check, row "Cache" (and infrastructure-specification.md > Start of the container, the nginx excerpt) | NFR1.7 says `index.html` is always checked again, but no artifact says which header does that. Only the one-year rule is written. `frontend/docker/nginx.conf` sends no `Cache-Control` for `index.html` today, and nginx then sends only `Last-Modified` and `ETag`, so a browser may reuse the page without asking. The expected result "`/` ... not kept" can be read as "no one-year header", and such a check passes on exactly that behaviour. After a new version or a rollback, a reused `index.html` asks for file names that no longer exist and gets `404`. "Undoing the change" relies on the browser fetching the earlier `index.html`. | State the header for `index.html`, the other files without a hash and every page address (for example `Cache-Control: no-cache`; `no-store` for `config.json`), including that its block includes `headers.conf` again. Make the container check expect that exact value on `/` and `/results?from=BOG`. | New |
| R-02 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Container check, row "Missing script" | NFR9.4 asks for `404` for a missing script, style, font or image. The only rule shown matches names with a hash, and the existing `location /` answers any other missing file with `index.html` and `200`. The check tries only a script and does not say whether its name has a hash, so it can pass while a missing image or unhashed file still returns the page. | Say that any missing name with a file extension answers `404`, and have the check try a missing hashed script, a missing unhashed file and a missing image. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Browser tests in `e2e.yml`, step 3 | The test of the mode check runs before the stack starts, and its "mode off" case must reach the first test. The settings table takes the allowed addresses from the frontend's `config.json`, which is not being served at that point. The design does not say what that case runs or how it counts as passed with no stack. | Say what the "off" case runs (for example a separate one-test configuration that needs no frontend) and confirm that reading `config.json` happens after the mode check, not as part of it. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Changes | The table omits files that the listed gates need. `frontend/vitest.config.ts` has no coverage limits today. `angular.json` lints only `src/**`, and `format:check` in `package.json` does not cover `e2e/`. The `e2e` npm script is not listed. In `sonar-project.properties`, `sonar.test.inclusions` matches only `frontend/src/**/*.spec.ts`, so adding `frontend/e2e` to `sonar.tests` alone would leave those files unanalysed. | Add `vitest.config.ts`, `angular.json`, `package.json` and the TypeScript and ESLint settings to the table, and say that the Sonar test inclusions are extended for `frontend/e2e`. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Browser tests in `e2e.yml`, settings table | NFR15.3 is verified by "Playwright fails on console errors", but the settings do not include it, and `traceability.json` marks NFR15.3 `N/A`. The failure cases answered by Playwright (paused, expired, not reached) make Chromium log a console error for the failed request, so a plain "fail on any console error" rule would fail those tests. | Add the console rule to the settings, say which messages are expected in the failure cases, and trace NFR15.3 to it. | New |
| R-06 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/infrastructure-design/cicd-pipeline.md > Browser tests in `e2e.yml`, row "Allowed addresses" | The address the tests open the frontend at is not written. The gateway and the Collector allow only the origin `http://localhost:4200` (`FRONTEND_ORIGIN`), while Compose binds `127.0.0.1` and `verify.sh` uses `127.0.0.1` for its addresses. Tests opened at `http://127.0.0.1:4200` would be refused by both. | State that the tests open `http://localhost:4200`, or the value of `FRONTEND_ORIGIN`. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `aidlc engine sensor-traceability --stage infrastructure-design` | pass: true, 0 findings | Every upstream ID is listed with a valid row. It does not check whether an `N/A` or a target is correct (see the NFR15.3 finding). |

### Summary

The design fits the existing workflows, Compose stack and contracts, and I found nothing that stops it from being built. The one point to settle before the code plan is the cache header for `index.html`: it is required by NFR1.7, not specified, and the container check as worded could pass without it. No tests were run, since this is a design review.

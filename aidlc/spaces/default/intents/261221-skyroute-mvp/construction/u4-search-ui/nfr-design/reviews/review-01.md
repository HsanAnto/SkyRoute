## Review

**Verdict:** NOT-READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T19:11:31Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Critical | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/security-design.md > Tests never leave the machine, step 1 | The design says the Playwright start step "runs `scripts/require-stand-in.sh`. If it fails, no test starts." That file only defines functions and is meant to be sourced (its header: `. scripts/require-stand-in.sh` then `require_stand_in \|\| exit 1`, as `verify.sh` and `measure-search.sh` do). Running `bash scripts/require-stand-in.sh` prints nothing and exits 0 without checking anything (run during this review). Built as written, the guard always passes, so with real calls on the tests would spend the Ignav allowance, against NFR17.2 and the rule that automated tests never call real providers. The request filter does not help, because the provider call is made by the server side. The existing script test would not notice, since it tests the function and not how Playwright calls it. | State the exact call: from the repository root, source the script and call `require_stand_in` (for example `bash -c '. scripts/require-stand-in.sh && require_stand_in'`), and stop on a non-zero exit. The script's compose file path is relative, so name the working directory. Add a test that the Playwright start step itself stops when the mode is on or unreadable. | New |
| R-02 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/performance-design.md > Failures, last paragraph | "If the results part cannot be loaded ... the page shows M11 with 'Try again', which loads the page anew" has no owner. The results page is the part that did not load, so it cannot show the message, and `logical-components.md` lists no other component for it. On a direct opening of `/results` the main area would stay empty (against NFR13.2). Coming from the search page, the navigation fails and the address stays on the search page, so loading "the page" anew would lose the search. | Name the part in the start files that catches the failed load (for example a router navigation error handler with a small fallback page using the notice), and say that "Try again" loads the target address, with its search, anew. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/security-design.md > Traces, last paragraph | "The reference under an error comes from the `ApiError` of the failed call." `performance-design.md` also ends in "not reached" or "failed" for a `200` that is unreadable or whose offers all fail the check. In those cases there is no `ApiError`, yet M11 and M38 must show a reference (R6, NFR11.2). | Say that for a rejected `200` the reference is the `correlationId` of the `ApiResponse`. | New |
| R-04 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/security-design.md > Content policy and headers | NFR9.5 asks for a check of the built `index.html` in `ci-frontend.yml`. No design file plans that step; only the build setting is described (`performance-design.md`, Loading the pages), and the supply chain section lists the Trivy step as the change to that workflow. | Add the CI step that fails when the built `index.html` holds a script or event handler written inside the page. | New |
| R-05 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/security-design.md > Traces, marker check in verify.sh | The correlation ID proves the right trace was read, but not that the gateway's spans are already in it. The services export in batches, so a trace read early can hold some spans and not the gateway's server or client span, and the absent marker then passes for the wrong reason. | Require the check to wait until the gateway's server and client spans (and the `search-service` span) are present before looking for the marker. | New |
| R-06 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u4-search-ui/nfr-design/logical-components.md > Shared resources, the stack of `e2e.yml` | "Each run uses its own dates, so it does not depend on stored results" means every search spends one of the 30 daily Ignav calls (`IGNAV_DAILY_CAP`), which `search-service` also counts for the stand-in (`services/search-service/README.md`). `verify.sh` spends some on the same stack first, and repeated local runs on one day would end in the paused message and failing tests. | Say how the tests stay under the cap: for example a higher `IGNAV_DAILY_CAP` for test runs, or reusing dates so stored results answer where freshness does not matter, with the expected call count per run. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| aidlc engine sensor-traceability (nfr-design) | PASS: 0 findings, no gaps, orphans or invalid targets | All upstream NFR IDs have a row; it does not check that a target is complete (see the NFR9.5 and NFR17.2 rows above) |
| `bash scripts/require-stand-in.sh` (spot check) | Exit 0, no output | Confirms the Critical finding: running the file checks nothing |

### Summary

The content policy, outside-text handling, new-tab flow and trace changes hold up against the existing code. The one blocking problem is that the guard keeping tests away from real Ignav calls, as described, never fails; it needs a small, precise correction.

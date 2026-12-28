## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-28T20:59:42Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Minor | services/search-service/src/main/java/com/skyroute/search/config/SearchServiceConfiguration.java > client() and services/search-service/src/main/java/com/skyroute/search/adapters/out/http/ProviderClient.java > constructor (setReadTimeout) | The HTTP client of each site gets the site's search limit as its read limit (`new ProviderClient.Limits(connectTimeout, searchTimeout)`, then `setReadTimeout(limits.answer())`). Booking-link lookups go through the same client with `PROVIDER_LINK_TIMEOUT_MS` (6,300 ms, the same for every site). For SerpApi the search limit is 4,000 ms, so a link answered after 4 to 6.3 s is cut at 4 s, stays counted against the monthly allowance and the traveler gets an error. No SerpApi offer carries a booking token yet (the stand-in files have none), so nothing fails today; it will with provider-serpapi. | Give the client the larger of the search and link limits as its second guard (each call already brings its own limit), and add a client test with a short search limit and a longer link limit. Do this no later than U5. | New |
| R-02 | Minor | docs/06-non-functional-requirements.md > Resources row | The added text says "each Spring Boot service has a 384 MB heap cap". provider-ignav is a Spring Boot service started with `-Xmx256m` (providers/provider-ignav/Dockerfile). | State the real caps: 384 MB for api-gateway and search-service, 256 MB for provider-ignav. | New |
| R-03 | Minor | docs/05-flows.md > search sequence diagram and the parallel-calls bullet; docs/02-architecture.md > table row "search to each provider" | Both say a call is repeated after "connection refused or HTTP 5xx". The code also repeats after a lost connection (OutcomeReason.CONNECTION_LOST is repeatedWhenFast), which can happen after the real site was already called, so one search can count two calls of the allowance. provider-internal.yaml and BR1.4 say so; these two documents do not. | Add the lost connection to both documents. | New |

### Verification

**Read and traced**

- Code of AskSite, SearchFlights, SiteCircuit, CircuitPort, ProviderClient, ProviderAnswerReader, ProviderContract, screening, grouping, score, tags, summary, price conversion, quota adapter and both Redis scripts, stored results, GetOffer, RequestBookingLink, settings and wiring.
- Gateway: both web filters, SearchEnding, SearchSummary, GatewayProblemHandler, application.yml.
- Contract diffs of public-search.yaml and provider-internal.yaml against the DTOs; BR1.1 to BR10.2 against the code.
- scripts/load-test.sh, tests/load/container-memory.sh, search.js, load.settings, require-stand-in.sh; Compose, Dockerfile and workflow diffs; dashboard queries against metric names; results of the final complete load test.

**Attempts to break it that did not succeed**

- Circuit passes and call places are released on every path read, including an unexpected error; a retry is never the trial.
- Each call reserves and settles its own call; `IGNAV_CALLS_ALREADY_USED` is subtracted from the cut-off inside the one reservation step, so neither the setting nor a retry passes the 90% cut-off.
- Money stays `BigDecimal` with bounded input; no floating point found on the price path.
- The internal header is removed at commit on every route; gateway labels come from two enumerations and a boolean.
- The load test uses its own project, network, volumes and settings file, and removes only those; a missing memory value fails the run.
- All file targets with a path in traceability.json exist.

**Commands run**

| Command | Result |
| --- | --- |
| `bash scripts/test-require-stand-in.sh` | All cases passed |
| `bash scripts/test-load-test.sh` | 63 of 63 cases passed, exit 0 |
| `services/search-service/mvnw -B -f services/search-service/pom.xml spotless:check verify` (command 6) | 848 tests, 0 failures, 0 errors, 0 skipped; coverage checks met; BUILD SUCCESS |
| `services/api-gateway/mvnw -B -f services/api-gateway/pom.xml spotless:check verify` (command 7) | 150 tests, 0 failures; coverage checks met; BUILD SUCCESS |
| `providers/provider-ignav/mvnw -B -f providers/provider-ignav/pom.xml spotless:check verify` (command 8) | 369 tests, 0 failures; coverage checks met; BUILD SUCCESS |

The three test counts are those code-summary.md reports.

**Not run**

- scripts/load-test.sh, verify.sh, measure-search.sh and Playwright: excluded for this review, because they use or change the running stack. Their results were not reproduced; only the saved results of the load test were read.
- The changed workflows, Trivy and SonarCloud run only on the pull request.
- The frontend suite (this Unit changes no frontend file) and the four patches under target/u7 applied one by one.
- scripts/measure-search.sh, scripts/test-load-test.sh internals beyond its assertions on which stack it touches, and tests/load/large-answers.pl and span-times.pl were not reviewed line by line.
- No command was denied.

### Summary

No Critical or Major defect was found in the concurrency, allowance, contract, gateway or load-test paths that were traced. The three Minor points are a link limit that will bite when SerpApi offers booking links, and two places where the documents differ from the code.

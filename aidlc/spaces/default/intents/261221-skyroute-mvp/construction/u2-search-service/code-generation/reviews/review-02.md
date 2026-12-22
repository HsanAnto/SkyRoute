## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T05:27:53Z
**Iteration:** 2
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Critical | services/search-service/src/main/java/com/skyroute/search/adapters/out/redis/RedisAccess.java > `start()`, `connect()`, `isRunning()` | A start-up race can leave the service without Redis until it is restarted. `start()` assigns `connector` only after the new thread has been started, and the loop in `connect()` begins with `isRunning()`, which is `connector != null`. If the thread runs before the assignment, the loop exits without one attempt and `connected` stays false for good. Every search and offer detail then answers 503. Health stays UP, and no "Redis is not answering" line is logged by the connector, because it never tried. A probe of the same start pattern in jshell lost the race 240 times in 1,000,000 on 20 processors. The rate at a real cold start was not measured. This breaks the promise that no restart is needed (WF4, NFR4.4), and it can also make the tests that start the service fail now and then. | Do not let the loop depend on a field that is assigned after the thread starts. For example, create the thread unstarted, assign `connector`, then start it; or stop the loop with its own flag that is set before the start. Add a test that shows the connector makes its attempt even when it runs before `start()` has returned (an injectable thread starter that runs the task inline does this). | Resolved (reviewer) |
| R-02 | Minor | services/api-gateway/src/main/java/com/skyroute/gateway/adapters/in/web/OfferErrorWebFilter.java > `filter`, and GatewayProblemHandler.java > `handle` | An offer ID can still reach the gateway log. When a routing error on an offer path is not one of the classified kinds (for example search-service closing the connection before it answers), `GatewayProblemHandler` passes it on. Spring Boot's default handler then logs a 500 with the method, the path and the query of the request, so the line holds the offer ID. This was read from the bytecode of `AbstractErrorWebExceptionHandler.logError` and `formatRequest` in Spring Boot 4.2.1, not reproduced. `OfferPath` states that an offer ID is not written to logs, and only the 504 and 503 failures are tested. | Answer unclassified errors on offer paths inside the gateway, or otherwise keep the default handler from printing the address. Add a test that makes the stub drop the connection and checks the captured log for the ID. | Resolved (reviewer) |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/code-generation/traceability.json > `AC2.7.4`, `NFR10.1` | Two rows say OK for things the source does not show. `AC2.7.4` requires SkyRoute Air to be queried live, but this Unit has no SkyRoute Air provider and `SearchFlights` handles the Ignav profile only. `NFR10.1` is OK, while code-summary.md says it is not verified yet. | Mark `AC2.7.4` as belonging to the later Unit that adds SkyRoute Air. Mark `NFR10.1` as deferred to CI, or state in its target that it is verified only there. | Resolved (reviewer) |
| R-04 | Minor | docs/adr/0007-provider-quotas-in-search-service.md > Decision | The accepted ADR says a call is counted only when it was real and successful. The code reserves a call before making it, keeps it counted when the outcome is unknown, and limits failed calls per day. The service README and docs/03 point to this ADR for the reservation, which it does not mention. The project rule asks that docs/ or an ADR be updated in the same piece of work; code-summary.md lists this as open point 4. | Amend ADR 0007 (or add an ADR) with the reserve and settle step, the unknown-outcome rule and the failed-call limit. | Resolved (reviewer) |
| R-05 | Minor | services/search-service/src/main/java/com/skyroute/search/domain/AirportDirectory.java > `Suggestion.ORDER` | Cities are ordered by raw character codes, so a city with an accented letter sorts after every plain one. For a query such as "sa", "São Paulo" comes after all other large "Sa..." cities and can fall outside the 10 suggestions, although matching ignores accents. | Order by the accent-free lower-case city that `Entry` already holds, and add a test with an accented city. | Resolved (reviewer) |
| R-06 | Minor | services/api-gateway/src/main/java/com/skyroute/gateway/adapters/in/web/OfferErrorWebFilter.java > `quotesTheAddress`, and GatewayProblemHandler.java > `logFailure` | On offer paths, an unexpected fault inside the gateway (not only a routing failure) is now logged as one `WARN` line holding the exception class name, with no stack trace and no cause. A programming error there would be hard to find, and it does not show as an error in the log. | For the unclassified case (`INTERNAL_ERROR`), log at `ERROR` and include the stack frames and cause class names, without any exception message. | New |
| R-07 | Minor | services/api-gateway/src/main/java/com/skyroute/gateway/adapters/in/web/GatewayProblemHandler.java > `handle` (`instance`), and OfferPath.java > `hideId` | The gateway's Problem answers for offer details set `instance` to `/api/v1/offers/{offerId}`. Braces are not allowed in a URI reference, which RFC 9457 requires for `instance`, so a client that parses it as a URI would fail. search-service answers `/api/v1/offers` for the same resource. | Use `/api/v1/offers` as `instance` in the gateway's answer, as search-service does; keep the route form for spans only. | New |

> R-01 Reviewer note: `RedisAccess.start` sets `running` before the thread exists and `connect()` reads that flag, not `connector`. `RedisClientTest.connectsAlsoWhenItsThreadRunsBeforeStartReturns` runs the task before the thread is returned; with the old loop condition it would make no attempt and fail. A stop followed by a start was read through and shows no new defect: a connected service stays connected, and an unconnected one gets a new connector.

> R-02 Reviewer note: `OfferErrorWebFilter` now replaces every error on offer paths that is not a deliberate status, and `GatewayProblemHandler` answers it. `noOfferIdReachesTheLogOrTheAnswerWhenSearchServiceDropsTheConnection` covers the dropped connection. A throwaway run of the built gateway against a stub also cut the response after the headers and made a client leave before the answer: no offer ID appeared in the log in either case.

> R-03 Reviewer note: `AC2.7.4` is `N/A` to `u7-multi-provider-search` and `NFR10.1` is `N/A` with the reason that only CI checks it.

> R-04 Reviewer note: ADR 0007 has an amendment with reserve and settle, the unknown-outcome rule, the limit of 30 failed calls and the Redis-down rule, and it says it replaces the old counting sentence. It agrees with `reserve.lua`, `settle.lua` and `RedisQuotaAdapter.settle`.

> R-05 Reviewer note: `Suggestion.ORDER` compares the accent-free city. `AirportDirectoryTest.ordersCitiesWithoutLookingAtTheirAccents` expects Santiago, São Paulo, Savannah, which the old order by raw city would not give.

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `aidlc engine sensor-traceability --stage code-generation` on traceability.json | `{"pass":true,"gaps":[],"orphans":[],"missing_from_table":[],"missing_from_upstream_ids":[],"invalid_entries":[],"invalid_targets":[],"findings_count":0}` | Structure and targets resolve. |
| Existing surefire reports (read, not re-run) | search-service 363 tests, api-gateway 52 tests; 0 failures, 0 errors, 0 skipped | Agrees with code-summary.md. |
| Existing JaCoCo reports (read) | search-service 96.9% overall, 96.8% domain; api-gateway 95.7% overall, 95.2% domain | Coverage floors of 70% and 80% are met. |
| Throwaway run of the built gateway against a stub, on spare ports, no file written | Upstream cut after the headers and client gone before the answer: no offer ID in the log | Supports R-02 as fixed. The Compose stack was not touched. |

`scripts/verify.sh` and `scripts/measure-search.sh` were not run, as instructed; their results in code-summary.md are not independently confirmed. code-summary.md already records one unexplained failure of the load check as an open point, for the person to weigh.

### Summary

All five earlier findings are fixed, and reading the quota scripts, the Redis adapters, the provider call, validation, pricing and the error answers turned up no blocking defect. Two small points remain in the gateway's new error handling.

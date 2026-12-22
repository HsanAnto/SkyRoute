## Review

**Verdict:** NOT-READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-22T05:17:39Z
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Critical | services/search-service/src/main/java/com/skyroute/search/adapters/out/redis/RedisAccess.java > `start()`, `connect()`, `isRunning()` | A start-up race can leave the service without Redis until it is restarted. `start()` assigns `connector` only after the new thread has been started, and the loop in `connect()` begins with `isRunning()`, which is `connector != null`. If the thread runs before the assignment, the loop exits without one attempt and `connected` stays false for good. Every search and offer detail then answers 503. Health stays UP, and no "Redis is not answering" line is logged by the connector, because it never tried. A probe of the same start pattern in jshell lost the race 240 times in 1,000,000 on 20 processors. The rate at a real cold start was not measured. This breaks the promise that no restart is needed (WF4, NFR4.4), and it can also make the tests that start the service fail now and then. | Do not let the loop depend on a field that is assigned after the thread starts. For example, create the thread unstarted, assign `connector`, then start it; or stop the loop with its own flag that is set before the start. Add a test that shows the connector makes its attempt even when it runs before `start()` has returned (an injectable thread starter that runs the task inline does this). | New |
| R-02 | Minor | services/api-gateway/src/main/java/com/skyroute/gateway/adapters/in/web/OfferErrorWebFilter.java > `filter`, and GatewayProblemHandler.java > `handle` | An offer ID can still reach the gateway log. When a routing error on an offer path is not one of the classified kinds (for example search-service closing the connection before it answers), `GatewayProblemHandler` passes it on. Spring Boot's default handler then logs a 500 with the method, the path and the query of the request, so the line holds the offer ID. This was read from the bytecode of `AbstractErrorWebExceptionHandler.logError` and `formatRequest` in Spring Boot 4.2.1, not reproduced. `OfferPath` states that an offer ID is not written to logs, and only the 504 and 503 failures are tested. | Answer unclassified errors on offer paths inside the gateway, or otherwise keep the default handler from printing the address. Add a test that makes the stub drop the connection and checks the captured log for the ID. | New |
| R-03 | Minor | aidlc/spaces/default/intents/261221-skyroute-mvp/construction/u2-search-service/code-generation/traceability.json > `AC2.7.4`, `NFR10.1` | Two rows say OK for things the source does not show. `AC2.7.4` requires SkyRoute Air to be queried live, but this Unit has no SkyRoute Air provider and `SearchFlights` handles the Ignav profile only. `NFR10.1` is OK, while code-summary.md says it is not verified yet. | Mark `AC2.7.4` as belonging to the later Unit that adds SkyRoute Air. Mark `NFR10.1` as deferred to CI, or state in its target that it is verified only there. | New |
| R-04 | Minor | docs/adr/0007-provider-quotas-in-search-service.md > Decision | The accepted ADR says a call is counted only when it was real and successful. The code reserves a call before making it, keeps it counted when the outcome is unknown, and limits failed calls per day. The service README and docs/03 point to this ADR for the reservation, which it does not mention. The project rule asks that docs/ or an ADR be updated in the same piece of work; code-summary.md lists this as open point 4. | Amend ADR 0007 (or add an ADR) with the reserve and settle step, the unknown-outcome rule and the failed-call limit. | New |
| R-05 | Minor | services/search-service/src/main/java/com/skyroute/search/domain/AirportDirectory.java > `Suggestion.ORDER` | Cities are ordered by raw character codes, so a city with an accented letter sorts after every plain one. For a query such as "sa", "São Paulo" comes after all other large "Sa..." cities and can fall outside the 10 suggestions, although matching ignores accents. | Order by the accent-free lower-case city that `Entry` already holds, and add a test with an accented city. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| `aidlc engine sensor-traceability` for traceability.json | `{"pass":true,"gaps":[],"orphans":[],"missing_from_table":[],"missing_from_upstream_ids":[],"invalid_entries":[],"invalid_targets":[],"findings_count":0}` | Structure and targets resolve. It does not check that a target really covers its ID (see the third finding). |
| jshell probe of the thread start pattern in `RedisAccess.start()` (no file written) | lost 240 of 1,000,000; 20 processors | Confirms that the race in the Critical finding can happen. It is a copy of the pattern, not a run of the service. |
| Existing surefire reports (read, not re-run) | search-service 361 tests, api-gateway 51 tests; 0 failures, 0 errors, 0 skipped | Agrees with code-summary.md. |

### Summary

The quota, settlement, failure classification and contract work held up under checking. The one blocking problem is a start-up race in the Redis connector that can silently disable search and offer details until a restart; it needs a small fix and a test.

# NFR Design - u2-search-service - Questions

Inputs read: `construction/u2-search-service/nfr-requirements/` (all files and the review), `construction/u2-search-service/functional-design/functional-spec.md` and `rules.md`, `inception/contract-design/contract-summary.md`, `services/api-gateway/src/main/resources/application.yml`, `infra/docker-compose/docker-compose.yml`.

Already settled and not asked again: Redis with one save per second on a named volume; the reservation of a call in one atomic step; the 3 s time limit with Resilience4j; no retry or circuit breaker before phase 2; `503` while Redis is down; the measurements of U2.

## Q1. [Architect] Real calls that time out or fail

A call that times out or fails is given back, because only successful calls count (FR4.5). But Ignav may still have charged it. If Ignav became slow, repeated searches could use up the real allowance while our counters stay still.

A. Add a separate daily limit on failed calls: each timed-out or failed call counts there and is never given back; at 30 in one UTC day the provider is skipped with `SKIPPED_QUOTA` until the next day. The number is configuration. The quota counters still count only successful calls
B. Accept the risk and write it down; the owner checks Ignav's dashboard
C. Count timed-out calls as used in the normal quota, and give back only calls that clearly failed (connection refused, or an error answer). This changes FR4.5
X. Other (please specify)

[Answer]: A. Add a separate daily limit on failed calls: each timed-out or failed call counts there and is never given back; at 30 in one UTC day the provider is skipped with `SKIPPED_QUOTA` until the next day. The number is configuration. The quota counters still count only successful calls

## Q2. [Architect] The other seven findings on the quality requirements

They are: the Redis memory limit and what it may remove (major), the worst-case time test, the `413` answer missing from the contract, offer IDs in trace addresses, the gateway's 10-connection limit, two missing checks, and how fast Redis reconnects.

A. Correct all seven in the requirements now and design them here. This includes raising the gateway's connection limit to 50
B. Leave the requirements as they are and only cover the findings in this design
X. Other (please specify)

[Answer]: A. Correct all seven in the requirements now and design them here. This includes raising the gateway's connection limit to 50

## Ambiguity check

- Q1, calls that never left: when the adapter is not running, the connection is refused and nothing can have been charged. Counting those would block a provider for the day only because its container was down. They are not counted; shown in the summary for confirmation.
- Q1, simulated calls: a timeout does not say whether the call was real, so failed calls to WireMock count too. The limit is configuration.
- Q1, calls at the same moment: the limit is checked when a call is reserved, so calls already running can pass it by at most the number running, which the daily cap keeps under 30.

## Consolidated Summary Confirmation

- Failed calls: a call that times out or gets an error answer adds 1 to a daily counter that is never given back; at 30 (configurable) the provider is skipped until the next UTC day. A refused connection to the adapter is not counted. The quota counters still count only successful calls (Q1).
- Counters: one Redis entry per provider holds all its counters and never expires; the service removes ended months and days itself. Redis may use 80 MB of its 128 MB and, when full, removes only entries that expire, which are the stored results.
- Time: giving a call back and storing the result are sent to Redis together, so the slowest search is 3 s for the provider, 0.6 s for Redis and 0.2 s for our own work, 3.8 s in total.
- Redis: 200 ms per use; while it is disconnected, requests fail at once instead of waiting; it tries to reconnect at least every 2 s.
- Provider call: runs on its own light thread under the Resilience4j time limiter, cancelled at 3 s, keeping the correlation ID and the trace; at most 50 at once.
- Oversized provider answer (over 5 MB): abandoned as `ERROR` and counted as a failed call.
- Gateway: connection limit 50; the offer ID is replaced by its route in the traces of the gateway and this service.
- Contract: `413 /problems/payload-too-large` is added to C1 for bodies over 16 KB.
- The requirements are corrected for all seven findings, and the functional rules for the failed-call limit (Q2).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

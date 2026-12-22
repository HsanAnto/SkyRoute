# Reliability Requirements - u2-search-service

Inputs: `construction/u2-search-service/functional-design/functional-spec.md` (WF2 to WF5) and `rules.md` (BR1.4, BR3.1 to BR3.4, BR4.5, BR5.4 to BR5.6, BR7.4, BR8.2), `inception/requirements-analysis/requirements.md` (NFR4, NFR12, NFR13), `inception/contract-design/contract-summary.md` (C1, C2, C7), ADR 0007, `nfr-requirements-questions.md` Q1.

There is no availability target: the stack runs on demand on a laptop. Reliability here means that every failure is bounded, visible and never spends the free allowance.

## Failure behavior

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR4.1 | A provider that is down, slow or answers badly never makes the service hang or fail unexpectedly: the search answers `503 /problems/no-provider-available` within NFR1.1 | Integration tests: refused connection, 500, malformed body, delay over 3 s |
| NFR4.2 | A stored result keeps answering while the provider is down | Integration test |
| NFR4.3 | With Redis down, searches and offer details answer `503` and airport suggestions answer `200` | Integration test with Redis stopped |
| NFR4.4 | The service works again within 10 s of Redis coming back, without a restart; it also starts while Redis is down. The wait between reconnection attempts is at most 2 s | Integration test that keeps Redis stopped for 60 s, then starts it |
| NFR4.5 | A failed write of a stored result, or a failed return of a reservation, is logged and counted and does not change the answer | Integration test |

Retries and the circuit breaker are not part of this Unit; they arrive in phase 2 (F2-3).

## Keeping the counters

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR17.5 | Redis saves to disk once per second on a named volume. A crash loses at most about one second of counting; a normal restart loses nothing (Q1) | Stack check: count, restart the Redis container, read the counter |
| NFR17.6 | A call left counted by a crash in the middle of a search is accepted; the counter errs on the safe side | Review |
| NFR17.7 | The Compose README says that `docker compose down -v` deletes the Redis volume and resets the quota counters, and that Ignav's own dashboard is the source of truth for the real allowance used (Q1) | Pull request review |
| NFR17.8 | The service README gives the exact steps to set a counter, and to clear stored results without touching the counters | Pull request review; steps run once on the local stack |

Stored results need no backup: losing them only costs a new search.

## Start-up and health

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR13.1 | The service starts with `docker compose up`, is healthy within the 5 minutes agreed for the `apps` profile, and has a README | Stack check; review |
| NFR13.2 | A missing or invalid airport list, rate file or setting stops the start with a message naming it (BR1.4) | Start-up tests |
| NFR13.3 | Health stays `UP` while Redis or the provider is down, because airports still work and a restart would not help; their state is visible in the metrics | Integration test |
| NFR13.4 | On shutdown the service finishes the running searches, for up to 5 s, so that reservations are settled | Integration test |

## Quality gates

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR12.1 | At least 80% line coverage of the domain layer and 70% of the service | JaCoCo in CI |
| NFR12.2 | No blocking static-analysis issue; formatting clean; hexagonal rules hold | SonarCloud, Spotless and ArchUnit in CI |
| NFR12.3 | Domain rules, and the partial-result and quota behavior, are written test-first | Code plan and review |
| NFR12.4 | Requests and answers are validated against the C1 and C2 files in `contracts/`, and the rate file against its C7 schema | Contract tests |

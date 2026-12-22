# NFR Requirements - u2-search-service - Questions

Inputs read: `construction/u2-search-service/functional-design/` (`functional-spec.md`, `rules.md`, `entities.md`, and its review), `inception/requirements-analysis/requirements.md` (NFR1 to NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C7, C8), `docs/02-architecture.md`, `docs/06-non-functional-requirements.md`, ADR 0007, and the current Compose stack.

Already settled and not asked again:
- Provider limit 3 s, no retry or circuit breaker before phase 2; gateway limit 4 s; each use of Redis limited to 200 ms (functional design).
- Cached search p95 under 300 ms (NFR2); 384 MB heap (NFR16); coverage 80% domain and 70% overall (NFR12).
- Traces, logs, metrics endpoint and health as built in phase 0. No alerting and no availability target: the stack runs on demand on a laptop.
- The k6 load tests run in phase 2 (`docs/06`).

## Q1. [Operations engineer] How safely the call counters are kept

Redis currently saves nothing to disk, so a restart forgets how many Ignav calls were used (ADR 0007 asks for persistence from phase 1).

A. Save to disk once per second, on a named volume. A crash can lose the last second of counting, normally one call or none, and the 10% margin covers it
B. Save on every write. Nothing is lost, but every reservation and every stored result waits for the disk
X. Other (please specify)

[Answer]: Option 1. Also document in the Compose README that `docker compose down -v` deletes the Redis volume and resets the quota counters, and that Ignav's own dashboard is the source of truth for the real allowance used.

## Q2. [Architect] The findings of the design review

The review found the functional design sound and left 2 major and 8 minor points. The major ones: the design never says that a price is the total for all passengers, and a very long provider offer ID would be listed but could not be opened.

A. Fix all ten in the design now: price is the total for all passengers and all flights (also written in C2); an offer whose ID is over 256 characters is left out; and the eight smaller clarifications as the review asks
B. Fix only the two major points now; carry the other eight into the code plan
C. Leave the design as it is and carry all ten into the code plan
X. Other (please specify)

[Answer]: A. Fix all ten in the design now: price is the total for all passengers and all flights (also written in C2); an offer whose ID is over 256 characters is left out; and the eight smaller clarifications as the review asks

## Ambiguity check

- Q1 "Option 1" is option A, save once per second on a named volume, with two additions to the Compose README.
- Q1 and Redis memory: Redis is limited to 128 MB. Stored results and counters share it, so when it fills up only stored results may be removed, never a counter that is still in use.
- Q2: units-generation gives the full provider metrics to U7. U2 measures only its own cache and quota; the split is in the summary.

## Consolidated Summary Confirmation

- Counters: Redis saves to disk once per second on a named volume; a crash loses at most about one second of counting. A restart keeps the counters (Q1).
- Compose README: `docker compose down -v` deletes the Redis volume and resets the quota counters; Ignav's own dashboard is the source of truth for the real allowance used (Q1).
- Redis memory: within its limit, only stored results are removed when space runs out; counters in use never are.
- Speed on the warm local stack: cached search p95 under 300 ms (NFR2); airport suggestions and offer details p95 under 200 ms; any search answers within 3.8 s. Measured with a local script in this Unit and with k6 in phase 2.
- Load: one instance, up to 20 searches at once without errors, with the daily cap raised for that check. The service keeps no state of its own.
- Failure: with Redis down, searches and offer details answer `503` and airports keep working; the service recovers by itself within 10 seconds of Redis coming back. Its health check stays `UP` while Redis is down.
- Security: no login (public search); every input has a size or range limit; provider error text, offer IDs that cannot be read and booking links are never written to logs or traces; no provider key in this service; Redis is reachable only inside the Compose network.
- Measurements in U2: provider latency and outcome, cache hits and misses, calls used and the cut-off per limit, offers left out. U7 adds the comparison across providers, the dashboard and circuit breaker state in phase 2.
- New libraries, all in the Tech Stack: Spring Data Redis, the Resilience4j time limiter, Testcontainers for Redis. No new technology and no new ADR.
- Design fixes: all ten review points are corrected in the functional design. The price is the total for all passengers, infants included, and all flights (Q2).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

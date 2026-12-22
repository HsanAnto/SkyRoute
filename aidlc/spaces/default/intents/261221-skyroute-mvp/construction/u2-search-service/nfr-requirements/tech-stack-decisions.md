# Tech Stack Decisions - u2-search-service

Inputs: project Tech Stack and ADR 0005, ADR 0007, `construction/u2-search-service/functional-design/functional-spec.md` and `rules.md`, `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md`, `inception/delivery-planning/bolt-plan.md` (B2 spikes), `nfr-requirements-questions.md`. Everything below is inside the affirmed Tech Stack; no new ADR is needed.

| Area | Choice | Why | Alternative not taken |
| --- | --- | --- | --- |
| Language and framework | Java 25, Spring Boot 4, the phase 0 service template | Already in place | - |
| Stored results and counters | Redis through Spring Data Redis | Tech Stack; expiry and atomic counters are built in (FR3.5, ADR 0007) | PostgreSQL: a second store for data that expires |
| Reserving a call | One Lua script run by Redis, checking and increasing every counter in one step | BR5.1: nothing can run between the check and the increase | Redis transactions with `WATCH`: retries under load for the same result |
| Provider time limit | Resilience4j time limiter around the HTTP call, with the HTTP client's own timeouts as a second guard | B2 spike; the limit covers connect, wait and body. U7 adds the circuit breaker and retry to the same place | HTTP client timeouts alone: they limit each wait, not the whole call |
| Decimal amounts | `BigDecimal`, half-even | Project rule, BR6.3 | - |
| Airport list | OurAirports snapshot reduced to the needed columns, committed as a resource, searched in memory | FR2.2; a few thousand rows need no database | Loading it into Redis: airports would fail when Redis is down |
| Exchange rates | YAML file mounted read-only, checked against the C7 schema at start | C7 | - |
| Redis persistence | Append-only file, saved every second, on a named volume | Q1, NFR17.5 | Save on every write: every reservation waits for the disk |
| Redis memory | `maxmemory` 80 MB with `volatile-ttl`; counters kept without expiry in one hash per provider | NFR16.6: only entries with an expiry can be removed, and only stored results have one | `volatile-lru` or `allkeys` policies with expiring counters: they can remove a counter in use |
| Redis client | Lettuce, 200 ms per command, commands refused while disconnected, reconnection delay capped at 2 s | NFR2.4, NFR4.4; the default delay grows to about 30 s | Client defaults |
| Metrics | Micrometer, scraped by Prometheus | Phase 0 base | - |
| Tests | JUnit 5, Mockito, AssertJ, ArchUnit, Testcontainers with the same Redis version as Compose, WireMock for the adapter | Team Testing Posture | In-memory Redis substitutes: forbidden by the project |

## Spikes before production code

Each has a note in `docs/learning/` with its outcome (B2, learning plan):

| Spike | Question it answers |
| --- | --- |
| Resilience4j time limiter | Does it stop at 3 s for connect, wait and body, release the thread, and keep the correlation ID and the trace? |
| Redis cache with expiry | How are results written, expired and read back after a format change, and what happens at the memory limit? |
| Quota counters | Do 50 threads with one call left make exactly one call, and does the counter survive a Redis restart? |

## To verify before use

- The Resilience4j release that supports Spring Boot 4, and its exact module names.
- The license of the OurAirports data (`docs/02` says it is to be verified). If it does not allow redistribution, the static list of FR2.2 is used.

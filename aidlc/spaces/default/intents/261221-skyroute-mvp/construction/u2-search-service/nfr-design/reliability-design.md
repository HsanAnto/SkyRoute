# Reliability Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/reliability-requirements.md` and `tech-stack-decisions.md`, `construction/u2-search-service/functional-design/functional-spec.md` (WF2 to WF5), `inception/contract-design/contract-summary.md` (C1, C2, C7), `nfr-design-questions.md` Q1.

## Failure of each dependency

| ID | Failure | What the service does |
| --- | --- | --- |
| NFR4.1 | Adapter not reachable: connection refused, address not found or connect limit reached | `ERROR`, call given back and not counted as failed, `503` |
| NFR4.1 | Adapter answers an error, or something unreadable | `ERROR`, settled as in the security design, `503` |
| NFR4.1 | Adapter does not answer in 3 s | `TIMEOUT`, counted as a failed call, `503` |
| NFR4.2 | Adapter down, search stored | `200` from the stored result; the adapter is not touched |
| NFR4.3 | Redis down | Read fails, reserve fails, so `ERROR` without a call and `503`. Offer details `503`. Airports `200` |
| NFR4.4 | Redis back | Lettuce reconnects by itself; the delay between attempts grows from 100 ms to at most 2 s |
| NFR4.5 | Settle or store fails after a good answer | The offers are returned; the failure is logged and counted |

The service starts without Redis: it connects in the background, with a connect limit of 200 ms and at most 2 s between attempts. A test starts the service with Redis down, checks the `503`, then starts Redis and checks the recovery.

## Retries and circuit breaker

None in this Unit. The adapter call sits behind one class that applies the time limit. In phase 2 (F2-3, U7) the retry and the circuit breaker are added in that class, and the rest of the service does not change.

## Keeping the counters

| ID | Design |
| --- | --- |
| NFR17.5 | `appendonly yes`, `appendfsync everysec`, no snapshot schedule, data on the named volume `redis-data`. The stack check writes a counter in a hash of its own (`quota:VERIFY`), waits for the next save, restarts the container, reads the counter and deletes the hash. It cannot use a real count, because the local adapter only makes simulated calls |
| NFR17.6 | Accepted: a call left counted by a crash is not corrected automatically |
| NFR17.7 | Text in `infra/docker-compose/README.md`, in a section about Redis data |
| NFR17.8 | Text in `services/search-service/README.md` with the exact commands: set one field of `quota:{provider}`, and delete only the keys that start with `search:` |

If the append-only file has a cut last line after a crash, Redis drops that line and starts, which is its default behavior.

## Start, health and stop

| ID | Design |
| --- | --- |
| NFR13.1 | The Compose service keeps its health check and README. It waits for the adapter to be healthy as today, and for Redis to be started but not healthy |
| NFR13.2 | Airports, rates and settings are read and checked while the application starts; the first problem found stops it with one clear line naming the file or setting |
| NFR13.3 | The Redis health indicator is turned off, so health does not follow Redis. `NFR11.12` and the outcomes show its state |
| NFR13.4 | Graceful shutdown with a limit of 5 s; Compose waits its default 10 s before killing the container |

## Quality gates

| ID | Design |
| --- | --- |
| NFR12.1 | The JaCoCo rules of the template stay: 80% for `domain`, 70% for the service |
| NFR12.2 | ArchUnit, Spotless and SonarCloud as in phase 0; ArchUnit also checks that only the Redis adapter uses Spring Data Redis and only the provider adapter uses Resilience4j |
| NFR12.3 | The code plan puts the failing test before the code for validation, pricing, ordering, status and quota rules |
| NFR12.4 | The contract test helper of phase 0 is extended to the airports and offers operations, C2 and the C7 schema |

## Recovery

- **Service**: restart the container; nothing is kept in it.
- **Counters lost**: set `lifetime` from Ignav's dashboard before enabling real calls (service README).
- **Change that goes wrong**: revert its squash commit and restart the stack. Stored results of another format version are ignored; the counters keep their format.

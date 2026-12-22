# Performance Design - u2-search-service

Inputs: `construction/u2-search-service/nfr-requirements/performance-requirements.md`, `scalability-requirements.md` and `tech-stack-decisions.md`, `construction/u2-search-service/functional-design/functional-spec.md` (WF1 to WF3), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-design-questions.md`.

## Time budget of one search

| Step | Limit | Redis waits |
| --- | --- | --- |
| Validate, build the key | part of 200 ms | - |
| Read the stored result | 200 ms | 1 |
| Reserve a call | 200 ms | 2 |
| Call the adapter | 3,000 ms | - |
| Settle the reservation and store the result, sent together | 200 ms | 3 |
| Price, order, write the answer | part of 200 ms | - |
| **Total** | **3,800 ms** | |

The gateway gives up at 4,000 ms, so the service always answers first.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR1.1 | The budget above. Settling and storing are two commands sent without waiting for each other, with one shared 200 ms limit |
| NFR1.2 | Resilience4j `TimeLimiter` of 3 s around the whole adapter call, which runs as a future on a virtual thread. On timeout the future is cancelled, which interrupts the HTTP call and frees its connection. The HTTP client keeps its own limits (connect 1 s, read 3 s) as a second guard |
| NFR2.1 | A cached search is one Redis read, one JSON parse, pricing in memory and one sort. No other call is made |
| NFR2.2 | At start the airports are loaded into an array with the code, city and name already in lower case and without accents. A query scans the array once; about 4,000 rows need no index |
| NFR2.3 | The offer ID carries the search fingerprint, so offer details are one Redis read by key |
| NFR2.4 | Redis command timeout of 200 ms and connect timeout of 200 ms. While disconnected, commands are refused at once instead of queued. When Redis has been down since the start, one attempt at a time tries to connect in the background and searches do not wait for it |
| NFR16.1 | Heap capped at 384 MB as in phase 0. Virtual threads keep 50 waiting calls cheap. An answer over 5 MB is cut off while it is read, before it is parsed |
| NFR16.2 | Redis `maxmemory` 80 MB; the rest of the 128 MB is for the append-only file rewrite and connections |

## Connections and threads

| Resource | Size | When it is full |
| --- | --- | --- |
| Gateway connections to this service | 50, in a pool of fixed size (today's setting of 10 has no effect) | A request waits at most 500 ms for a free connection, then gets `503 /problems/service-unavailable`; the 4 s limit starts once it has one |
| Adapter calls at once | 50, by a semaphore taken before the reservation | Outcome `ERROR` at once, with no reservation and no call |
| Redis connection | 1, shared; Lettuce sends commands from many threads on it | - |
| Request threads | Virtual threads | - |

## What is stored

- Key: `search:v1:{provider}:{fingerprint}`, where the fingerprint is the SHA-256 of the normalized search in hexadecimal (64 characters). `v1` is the format version.
- Value: JSON with the passengers and the usable offers in the provider's currency. Not compressed: at about 50 KB an entry it is not worth the work.
- Expiry: 30 minutes, set in the same command as the value.

## Measuring

`scripts/measure-search.sh` from phase 0 is extended with cached search, airports, offer details and the 20 searches at once. It runs on the local stack, not in CI, and prints p50, p95 and the failures.

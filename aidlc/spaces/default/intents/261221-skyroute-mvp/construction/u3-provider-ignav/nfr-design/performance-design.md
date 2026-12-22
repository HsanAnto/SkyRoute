# Performance Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/performance-requirements.md`, `scalability-requirements.md` and `tech-stack-decisions.md`, `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF1, WF2), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-design-questions.md`.

## Time budgets

| Step | Search | Link press |
| --- | --- | --- |
| Our own work | 200 ms | 200 ms |
| Read from Redis | 200 ms | 200 ms (search and link together) |
| Take the claim | - | 200 ms |
| Reserve | 200 ms | 200 ms |
| Call the adapter | 4,000 ms | 3,500 ms |
| of which the adapter waits for Ignav | 3,700 ms | 3,200 ms |
| Settle, and store or finish the claim, sent together | 200 ms | 200 ms |
| **Total in `search-service`** | **4,800 ms** | **4,500 ms** |
| Gateway gives up | 5,000 ms | 5,000 ms |

The 300 ms between the adapter's two limits cover reading, choosing and writing its answer, whose own target is 100 ms (NFR2.3).

A waiting press looks for the last time at 4,300 ms, which leaves 200 ms for that read, and then answers as a failed lookup. When the first press needs almost its whole 4,500 ms, a second one pressed at nearly the same moment can stop just before it. This is accepted: pressing again gives the stored link with no call.

## Settings of the limits

| Setting | Service | Default |
| --- | --- | --- |
| `IGNAV_SEARCH_TIMEOUT_MS`, `IGNAV_LINK_TIMEOUT_MS` | `provider-ignav` | 3700, 3200 |
| `PROVIDER_SEARCH_TIMEOUT_MS`, `PROVIDER_LINK_TIMEOUT_MS` | `search-service` | 4000, 3500 |
| `SEARCH_SERVICE_TIMEOUT_MS` | `api-gateway` | 5000 |

Compose writes all five with these defaults. The connect limits stay at 1 s inside each service, which refuses to start when the connect limit is not shorter. `verify.sh` reads the five values from the resolved settings and fails unless 3700 < 4000, 3200 < 3500, search + 800 < gateway and link + 1000 < gateway, with whatever values are set.

Two more times follow from `PROVIDER_LINK_TIMEOUT_MS`, so that changing it cannot let a second call start: a running claim lives for the limit plus 2.5 s (6 s by default), and a waiting press looks for the last time at the limit plus 0.8 s (4.3 s by default). A test sets another limit and checks both.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR1.1, NFR1.4 | In the adapter, a Resilience4j `TimeLimiter` for each operation around the whole call, which runs on a virtual thread. On timeout the call is cancelled, which interrupts it and closes the connection. The body is read inside the limit. The HTTP client keeps its own limits as a second guard |
| NFR1.2, NFR1.5 | The class that calls the adapter gets a second limiter for links. Both operations share the 50 places |
| NFR1.3 | The first budget. No step is added to a search |
| NFR1.6 | The second budget. The stored search and the link are read by one `MGET` |
| NFR1.7 | `response-timeout` in the metadata of the `search-service` route takes the setting. The global limit of the gateway stays at 4 s, so later routes do not inherit 5 s |
| NFR2.1 | A known link is one `MGET` and one JSON parse |
| NFR2.2 | One read of at most 1 MB and one parse, as before. The measuring script repeats both measurements with a stub of 200 offers and 2048-character tokens |
| NFR2.3 | Reading, mapping and choosing are in memory, with one pass over the answer |
| NFR16.1 | See "Memory" |

## Memory

- The adapter reads Ignav's answer as a stream: it goes to `itineraries` and reads one itinerary at a time, maps it to our types and drops the original. The answer is never held whole as text or as a tree.
- What stays in memory is the mapped offers, estimated at 3 to 5 MB for an answer of 5 MB. Twenty at once are about 100 MB of the adapter's heap of 256 MB.
- Numbers are read directly as `BigDecimal`.
- `search-service` receives at most 200 offers, under 1 MB. Its own limit of 5 MB for one answer stays.
- The estimate is checked by the measuring script: 20 searches at once with a stub answer just under 5 MB, then no out-of-memory error in the logs and no restart of either container. The script creates that stub through WireMock's admin address from inside its container, for one route used by nothing else, and removes it at the end, also when it fails. No 5 MB file enters the repository. The settings WireMock needs for it are in the infrastructure specification.

## Connections and threads

| Resource | Size | When it is full |
| --- | --- | --- |
| Gateway to `search-service` | 50 | As in U2: waits 500 ms, then `503` |
| `search-service` to the adapter | 50 places for searches and links | `503 no-provider-available`; for a press, claim state `NOT_STARTED` |
| Adapter to Ignav | No limit of its own; never more than the 50 above | - |
| Request threads of the adapter | Virtual threads, turned on in this Unit | - |

The adapter reuses connections to Ignav, so only the first call pays for the TLS handshake.

## Waiting for another press

The waiting press sleeps 100 ms on its virtual thread and reads the link and the claim with one `MGET`. At 50 waiting presses this is about 500 small reads a second, far below what Redis handles. It holds no call place and no reservation while it waits.

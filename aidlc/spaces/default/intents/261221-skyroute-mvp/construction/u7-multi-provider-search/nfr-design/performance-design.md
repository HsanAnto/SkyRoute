# Performance Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/performance-requirements.md`, `scalability-requirements.md` and `tech-stack-decisions.md`, `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF1, WF2, WF5, WF6), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-design-questions.md`.

## Three sites at once

- The request thread validates, starts one task for each active site on the existing executor of virtual threads, and waits for all of them. That executor already carries the correlation ID and the trace to other threads.
- Each task runs the whole part of its site (WF2) and always returns a result. An unexpected error inside a part is caught at its edge and becomes `ERROR` for that site.
- The request thread sets no limit of its own: every step of a part has one. It then prices, groups, scores and orders the offers alone, in memory.
- The structured concurrency of Java 25 is still a preview, so it is not used. The spike "three sites at once" confirms this form or changes it.

## Time budget of one search

| Step | Limit, Ignav | Limit, the others |
| --- | --- | --- |
| Validate, build the key | part of 200 ms | same |
| Read the stored result | 200 ms | same; SkyRoute Air has none |
| Circuit, place | in memory | same |
| Reserve the first call | 200 ms | same; SkyRoute Air has none |
| **Budget of the site**: first call, settle, wait, second reservation, second call | 12,300 ms | 4,000 ms |
| Settle the last call and store, sent together | 200 ms | same |
| Price, group, order, write the answer | part of 200 ms | same |
| **Total** | **13,100 ms** | **4,800 ms** |

The parts run side by side, so the search takes the longest one, under the gateway's 13,500 ms.

The budget is a fixed end time, noted just before the first call. Each call gets the time that is left until then, connection and reading included. When it is over, the call is cancelled and its connection closed. The HTTP client keeps its own limits as a second guard: 1 s to connect, and the whole budget to read.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR1.1, NFR1.2 | The simulated site takes 3.6 or 7.6 s; everything else is the table above without its worst case: three uses of Redis of a few milliseconds and work in memory |
| NFR1.3 | A failing site ends its own part. A retry adds at most its wait of 200 ms and one call. After 5 failures of 10 the circuit skips it at once |
| NFR1.4 | The fixed end time. The settlement, the wait and the second reservation of a retry are inside it |
| NFR1.5 | One end time for each site, from its settings |
| NFR1.6 | One task for each site |
| NFR1.7 | `latencyMs` runs from the start of the search to the end of the site's part, before settling and storing. The load test subtracts the largest one from the time it measured, so settling, storing, grouping, the gateway and the network remain |
| NFR1.8 | 50 places for each site, 50 connections at the gateway and 50 threads in each stand-in leave room for 20 searches at once |
| NFR2.1 | Two reads of Redis and one live call run side by side: about 100 ms for the call, and grouping of 150 offers in memory |
| NFR2.2 | Grouping uses a map by flight key and one sort, so its cost grows with the number of offers and not with its square |
| NFR2.3 | One call with an end time of 4 s, no Redis and no retry. Measured by step 4 of the complete load test |
| NFR2.4 | A filter that only sees the headers and the end of the answer; the body passes in parts, as today |

## Measuring at the gateway

The search time filter, only for `POST /api/v1/searches`:

1. On arrival it notes a time that never goes back.
2. Just before the answer's headers are sent, the header filter, which covers every route (security design), takes the summary header out and keeps its meaning: one of the four values, or unknown.
3. When the exchange ends, the search time filter reads that meaning and records once: finished, failed or abandoned by the browser.

| How the exchange ends | Recorded as |
| --- | --- |
| `200` | Trip type and source of the header, answered |
| `503` of `search-service` with the header | Trip type and source of the header, not answered |
| Any other `5xx`, `200` or `503` without a good header | Unknown; answered only for a `200` |
| Gateway error (no connection, 13.5 s over) | Unknown, not answered |
| The browser left | Unknown, not answered, time until it left |
| `4xx`, of the service or of the gateway | Nothing |

The gateway's own error answers are written after the filter has ended. Their time misses the writing of a short text, well under a millisecond.

## Load test

`scripts/load-test.sh` runs one k6 script in a container on the Compose network. Each step is a run of its own with its own targets, so a missed target does not hide the next one; the script ends with an error if any step failed.

| Order | Step | Short, on GitHub | Complete, local | Form |
| --- | --- | --- | --- | --- |
| 1 | Warm-up, not counted | yes | yes | A few searches until every site is `OK` |
| 2 | New, all sites working | - | 200 one way, 200 round trip | 10 travelers |
| 3 | Stored | 200 | 500 | 10 travelers repeat a few searches made just before |
| 4 | Details of a SkyRoute Air offer, live (NFR2.3) | - | 100 | One after another |
| 5 | New, SkyRoute Air failing | 100 one way, 100 round trip | 200 one way, 200 round trip | 10 travelers |
| 6 | Recovery, not counted | yes | yes | SkyRoute Air works again; searches until it is `OK`, for at most 60 s |
| 7 | 20 at once | 1 round | 70 rounds | 20 requests sent together, next round when all have ended |
| 8 | Largest stored answer | - | yes, informative | One traveler |
| 9 | Largest load on memory | - | 20 searches at once | See the scalability design |

- **Recovery**: after step 5 the circuit of SkyRoute Air is open for up to 30 s, and one good trial closes it. Without step 6 the next step would start with `CIRCUIT_OPEN`. If 60 s are not enough, the run fails there and says so.
- **New searches**: they leave from an airport that no other check uses. Destination and date come from a running number, so that no search repeats in a run. The complete stack starts empty; on GitHub no earlier check has stored a search from that airport.
- **Checks**: every answer is read and checked by BR9.2. The rate of good answers must be 100%, apart from the time targets.
- **Own work** (NFR1.7): a measurement of its own, the time of the request minus the largest `latencyMs` of the answer.
- **When a search fails**: its correlation ID is printed, and the script takes the lines with that ID from the logs of the gateway, the service and the adapter.
- **Gateway beside k6**: at the end the script reads the gateway's own measurement and shows it next to k6's.
- **Results**: a file with the times and a table for the pull request. On GitHub it is kept with the run, also when the step failed (NFR1.11). Nothing starts a second run.
- **Place in `e2e.yml`** (NFR1.9): after the stack check and the browser tests, on the same stack.

## Stand-ins

| Stand-in | Today's routes | Bogota to Barcelona, new | Routes of the load test |
| --- | --- | --- | --- |
| Ignav (existing) | As today | Its usual two offers | 50 offers after 3.6 s one way and 7.6 s round trip |
| SerpApi (new) | No offers | Two offers, one of them a flight of Ignav's | 50 offers after 1 to 2 s, evenly spread; 20 of them are flights of Ignav's |
| SkyRoute Air (new) | No offers | One offer of its own airline | 50 offers after 100 ms |

- With no offers on today's routes the existing checks keep their numbers (infrastructure question Q2). A site with no offers is `OK`, so those searches stay `COMPLETE`. The checks that change are listed in the reliability design.
- The answers are fixed files, as for Ignav today: the same flights for every date. So Ignav and SerpApi share flights in every search of the test.
- Details of a SkyRoute Air offer: the offer after 100 ms for the IDs its search answers have, `410` for any other.
- For steps 8 and 9 there are two routes with 200 offers from each site. One has answers of about 0.5 MB, which can be stored (limit 1 MB); the other has 1.8 to 2 MB. The script makes these answers and adds them to the running stand-ins, as `measure-search.sh` does today, so no large file is kept in the repository.
- SkyRoute Air's stand-in has a switch with two positions, working and failing. The load test turns it through the stand-in's own administration address, inside the Compose network.
- The two new ones follow C2, and a contract test checks every file against it.

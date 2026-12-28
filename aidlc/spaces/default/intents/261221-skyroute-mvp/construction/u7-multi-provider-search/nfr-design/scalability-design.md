# Scalability Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/scalability-requirements.md`, `construction/u7-multi-provider-search/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2), the code of `search-service`, `nfr-design-questions.md` Q1.

## Design per requirement

| ID | Design |
| --- | --- |
| NFR16.1 | `search-service` starts with a heap of 384 MB in a container of 832 MB; `api-gateway` stays. An out-of-memory error ends the service at once, as today, so it shows as a restart |
| NFR16.2 | The reader of the security design: 2 MB, one offer at a time |
| NFR16.3 | After the screening, the usable offers of a site are ordered by their price in one currency and the first 200 stay. Unusable offers never take the place of a usable one |
| NFR16.4 | One counter of 50 places for each site, inside its client. Searches, link lookups and live checks of that site share it; no site can take another's |
| NFR16.5 | 20 searches take 20 of the 50 places of each site and 20 of the gateway's 50 connections. Waiting costs a virtual thread, not a thread of the machine |
| NFR16.6 | The table below |
| NFR16.7 | Stored results and counters in Redis, circuits in memory; one copy of the service |
| NFR16.8 | The step below |

## Memory of one search

| What is held | For how long | At most |
| --- | --- | --- |
| The offer being read, for each site | Until the next one | About 10 KB |
| The usable offers of the three sites | Until the answer is sent | 6 MB, the size of their text |
| The text to be stored, for SerpApi and Ignav | Until Redis has it | 1 MB each, and up to twice that while it grows |
| The answer to the browser | Written in parts | One buffer |

20 searches at once therefore need about 120 MB for offers and 40 to 80 MB for storing. That leaves about 180 MB of the 384 MB for everything else.

**A correction to today's code.** A result is now written out whole before its size is compared with the limit of 1 MB. An answer of 2 MB would take 2 MB twice and then be thrown away. The writer will stop as soon as it passes 1 MB. The result is then not stored, as today, and the offers are still shown.

## The memory step (NFR16.8)

- 20 new searches at once on the route whose stand-in answers are 1.8 to 2 MB. The size is in fields that the service keeps, such as names, links and booking codes, not in fields it ignores.
- Every search must have the three sites `OK`, none from store, with 200 offers received from each. The number is read from the log line of each site, because the answer counts offers after grouping.
- The Ignav adapter answers with its largest result, a round trip with 200 offers. For it the script makes a stand-in answer with booking codes of 2,048 characters, names of 60 characters and 4 flights in each direction, the most the adapter keeps. U3 calculated about 0.95 MB for it; the real size is measured and written in the results. The answer of almost 5 MB that `measure-search.sh` makes does not serve, because its codes are short.
- Before and after the step the script reads the start count of the containers, whether one ended for lack of memory, the heap used and the highest memory of the container.
- If it fails, the limit of 2 MB goes down (requirements). The heap does not go up.

## Memory of the stack

| Containers | Limit |
| --- | --- |
| Today | 4,864 MB |
| `search-service`, from 512 to 832 MB | + 320 MB |
| Two new stand-ins, 448 MB each | + 896 MB |
| Ignav's stand-in, from 384 to 512 MB | + 128 MB |
| Grafana, from 256 to 384 MB | + 128 MB |
| **Always running** | **6,336 MB** |
| k6, only during a load test | + 256 MB |
| **During a load test** | **6,592 MB of 8,192 MB** |

The new stand-ins keep no journal of requests and no copy of long answers, as Ignav's does. Their limits are lowered if the memory step shows that they need less.

## Redis

- Nothing changes: 80 MB, oldest results out first, counters never removed.
- One search now sends up to three uses at once on the shared connection. With 20 searches that is 60 short commands, far below what one connection carries.

## Growth

- **A fourth site** (Duffel, later) is a new block of settings and its adapter. The client, the circuit, the places and the measurements are made for each configured site. Its name must be added to C1, C2 and the enumeration.
- **More copies of the service**: possible, with one circuit in each copy. Moving circuits to Redis would be a new decision.

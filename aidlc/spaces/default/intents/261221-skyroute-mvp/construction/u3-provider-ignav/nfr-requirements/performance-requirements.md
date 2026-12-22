# Performance Requirements - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF1, WF2) and `rules.md` (BR1.4, BR5.2, BR5.3, BR5.8), `inception/requirements-analysis/requirements.md` (NFR1, NFR2, NFR16), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-requirements-questions.md` Q1.

## Time limits

Every limit is the total time of a step, connection and body included, and each inner limit ends before the outer one.

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR1.1 | Adapter waits for Ignav, search | 3.7 s, of which at most 1 s to connect | Integration test with stubs: delayed answer, body sent in pieces, connection never accepted |
| NFR1.2 | `search-service` waits for the adapter, search | 4 s, up from 3 s | Integration test with a delay above 4 s; the existing test at the old limit moves with it |
| NFR1.3 | Longest time to answer any search | 4.8 s at `search-service`: 4 s for the adapter, three uses of Redis at 200 ms, 200 ms of its own | Integration test with the adapter never answering and each use of Redis delayed by 150 ms |
| NFR1.4 | Adapter waits for Ignav, link | 3.2 s, of which at most 1 s to connect | As NFR1.1 |
| NFR1.5 | `search-service` waits for the adapter, link | 3.5 s | As NFR1.2 |
| NFR1.6 | Longest time to answer any press, also one that waits for another | 4.5 s at `search-service`: 3.5 s for the adapter, four uses of Redis at 200 ms, 200 ms of its own | Integration test as NFR1.3, with a second press waiting |
| NFR1.7 | Gateway waits for `search-service` | 5 s on this route only, up from 4 s | Gateway route test at 4.9 s and above 5 s |

NFR1.1, NFR1.2, NFR1.4 and NFR1.5 are settings. Each service checks at start that its connect limit is shorter than its total limit. No service knows the limits of another, so the stack check compares the configured values and fails when an inner one is not shorter than the next.

## Response times on the warm local stack

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR2.1 | Link already looked up, at the gateway | p95 under 200 ms over 100 calls | Local script, not in CI |
| NFR2.2 | Cached search and offer details, at the gateway | Unchanged after this Unit: p95 under 300 ms and 200 ms, also with 200 offers and long booking tokens | The same local script with a large stub answer |
| NFR2.3 | Work of the adapter besides waiting for Ignav | p95 under 100 ms for 200 itineraries | Local script against the stand-in with no delay |

## Resource constraints

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR16.1 | Heap of the adapter and of `search-service` | At most 384 MB each, with 20 searches at once whose Ignav answers are each just under 5 MB. Nothing is promised for 50 such answers at once, which the daily limit of 30 real calls makes unrealistic | Heap cap in the image; the check of NFR16.4 repeated with a stub of that size, no out-of-memory error |

## Notes

- NFR1 asks for a p95 under 5 s with three providers and is measured in phase 2. The slowest possible search here takes 4.8 s at the service, so the target holds with little to spare (Q1).
- The single retry planned for phase 2 (F2-3) must fit inside the 4 s of NFR1.2.
- Ignav's real speed is unknown. The real-key demo measures it, and until then no document claims it.
- These limits replace the 3 s, 3.8 s and 4 s that `search-service` and `api-gateway` met before. Their tests, READMEs, the measuring script and `docs/` change in the same pull request.

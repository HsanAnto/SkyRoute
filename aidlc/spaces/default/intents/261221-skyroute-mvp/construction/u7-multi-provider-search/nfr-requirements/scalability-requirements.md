# Scalability Requirements - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF2, WF6) and `rules.md` (BR1.1, BR2.1, BR9.5, BR10.1), `inception/requirements-analysis/requirements.md` (NFR16, NFR17), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-requirements-questions.md` Q2.

| ID | Requirement | Target | Verification |
| --- | --- | --- | --- |
| NFR16.1 | Memory of the two services | `search-service`: heap raised from today's 224 MB to 384 MB, container from 512 MB to 832 MB (704 MB until the load test showed too little room). `api-gateway`: unchanged, 384 MB in 512 MB. No out-of-memory error and no restart in the complete load test | Settings read by the stack check; heap and container memory measured during the run; container state after it |
| NFR16.2 | Size of one site's answer | At most 2 MB, down from 5 MB; a larger one is abandoned as `ERROR`. An answer is read one offer at a time, so its text and its parsed form are never both held whole | Integration test just over the limit; 200 offers with long booking codes stay under it |
| NFR16.8 | Largest load on the memory | 20 new searches at once, where all three sites must be `OK`, not from store, with 200 offers each. The answers of the SerpApi and SkyRoute Air stand-ins are 1.8 to 2 MB; the Ignav adapter sends the largest it can produce, and its size is measured. No out-of-memory error and no restart | One step of the complete load test, on the container with its real limits |
| NFR16.3 | Offers of one site | At most 200 in one answer, so at most 600 in a search; more are cut to the 200 cheapest, logged and counted, also when an adapter forgets to do it | Unit test; load step of NFR2.2 |
| NFR16.4 | Calls at once | 50 places for each site, not shared: a slow site can use up only its own | Integration test: 50 calls waiting on one site, the other two still answer |
| NFR16.5 | Searches at once | 20 new searches, that is 60 calls to sites, without a failure | NFR1.8 |
| NFR16.6 | Memory of the whole stack | The limits of all containers, the new stand-ins included, stay under 8 GB; a stand-in does not run out of memory in the complete load test | `verify.sh`; container state after the run |
| NFR16.7 | Copies of the service | One in this intent. Stored results and counters are shared through Redis; the circuits are kept in memory, so with more copies each would have its own. Accepted | Review |

## Memory of `search-service`

| Part | Amount |
| --- | --- |
| Outside the heap (threads, classes, buffers), measured in phase 1 | up to 240 MB |
| Heap | 384 MB, the limit of NFR16 |
| Kept by the memory allocator of the C library, not known to the JVM (found in the load test of 2026-12-28) | about 90 MB with 20 processors; less with `MALLOC_ARENA_MAX=2`, which the image sets |
| Together, measured in the complete load test with that setting | at most 679 MB, in a container that then had 704 MB, without swap. With 832 MB, 153 MB (18%) are free. The first estimate, 624 MB, did not count the allocator |
| Answers in the worst case (NFR16.8) | 20 searches x 3 sites x 2 MB = 120 MB of text |

- The spike of phase 1 read 20 answers of 5.2 MB at once (104 MB of text) one item at a time inside a heap of 128 MB, with at most 103 MB used; holding the whole tree used up to 214 MB and failed at 128 MB. The offers kept until the answer is sent come on top, at most about the 120 MB again.
- That is an estimate, and NFR16.8 is the proof. If it fails, the size limit of an answer goes down; the heap does not go over 384 MB.
- All containers: 4,864 MB before this Unit, plus 320 MB for `search-service`, 448 MB for each of the two new stand-ins, 128 MB for Ignav's stand-in and 128 MB for Grafana, is 6,336 MB of the 8,192 MB allowed.

## Redis during the load test

- A complete run makes about 2,200 new searches, so about 4,400 stored results of 50 offers in 15 minutes. At an estimated 50 KB each they need about 220 MB, and Redis has 80 MB for data.
- Redis then removes the stored results closest to their end, and never a counter (U2). This is allowed: a new search needs no stored result.
- The stored-search step first makes the few searches it repeats and runs right after them, so its results are the last to be removed. If one were removed, the check for stored answers would fail the run and not change its times silently (BR9.2).
- With 10 travelers in normal use the 80 MB hold about 1,600 stored results, far above what a day's cap of 30 real calls can fill. The limit does not change.

## Growth

There is no automatic scaling in this intent. U5 and U6 replace a stand-in by an adapter; the limits above stay the same, and the complete load test runs again after each.

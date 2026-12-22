# Performance Requirements - u2-search-service

Inputs: `construction/u2-search-service/functional-design/functional-spec.md` (WF1 to WF3) and `rules.md` (BR3.1, BR5.6), `inception/requirements-analysis/requirements.md` (NFR1, NFR2, NFR16), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-requirements-questions.md`.

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR1.1 | Longest time to answer any search | 3.8 s at the service: one 3 s provider call, at most three waits for Redis of 200 ms each, and 200 ms for the service's own work | Integration test with the provider answering at 2.9 s and each use of Redis delayed by 150 ms; a second one with the provider never answering |
| NFR1.2 | Provider call limit | The call is abandoned 3 s after it starts, connection included | Integration test with a WireMock delay above 3 s |
| NFR2.1 | Cached search at the gateway | p95 under 300 ms over 100 sequential calls on the warm local stack, first call excluded | Local script in this Unit, not in CI; k6 in phase 2 (U7) |
| NFR2.2 | Airport suggestions at the gateway | p95 under 200 ms over 100 calls with different queries on the warm local stack | Local script, not in CI |
| NFR2.3 | Offer details at the gateway | p95 under 200 ms over 100 calls on the warm local stack | Local script, not in CI |
| NFR2.4 | Each use of Redis | Abandoned after 200 ms and treated as Redis being down | Integration test with a delayed Redis |

## Resource constraints

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR16.1 | Service heap | At most 384 MB, with the airport list loaded and 20 searches running | Heap cap in the image; the service stays healthy with no out-of-memory error during the check of NFR16.3 |
| NFR16.2 | Redis container | Redis data at most 80 MB, inside the current 128 MB container limit | Stack check reads the configured maximum; Testcontainers test of NFR16.6 |

## Notes

- NFR1 as a whole (three providers, p95 under 5 s) is measured in phase 2. NFR1.1 is this Unit's share of it.
- The gateway gives up at 4 s (C8). NFR1.1 leaves it 200 ms, so the traveler gets this service's own answer and not a gateway timeout.

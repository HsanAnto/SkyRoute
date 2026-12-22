# Scalability Requirements - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/functional-design/functional-spec.md` and `rules.md` (BR3.8, BR5.3, BR5.6), `inception/requirements-analysis/requirements.md` (NFR16, NFR17), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-requirements-questions.md` Q2.

| ID | Requirement | Target | Verification |
| --- | --- | --- | --- |
| NFR16.2 | Offers per search | At most 200, the cheapest first; the number left out is logged (Q2) | Unit test with 199, 200, 201 and mixed currencies |
| NFR16.3 | Size of a stored search | Under 1 MB with 200 offers at their maximum: a 2048-character token, two directions of four flights each (3 stops), and airline and aircraft names of 60 characters. Itineraries with more flights in one direction are left out, and longer names are cut | Integration test that stores and reads this result; unit tests at each maximum |
| NFR16.4 | Searches at once | 20 different searches at once through the gateway, stand-in answering after 1.5 s, all `200` within 4.8 s, daily cap raised for the check | Local script |
| NFR16.5 | Calls to the adapter at once | Searches and links share the 50 places `search-service` already has. The adapter accepts all 50 and needs no limit of its own | Integration test: the 51st call answers `503` with no reservation |
| NFR16.6 | Instances | One of each in this intent. The adapter keeps no state. Claims and links live in Redis, so more instances of `search-service` would still make one call per offer | The test of NFR17.6 runs with two service contexts on one Redis |
| NFR16.7 | New data in Redis | A stored link is at most 4 KB and a claim at most 200 bytes. Both always expire, so when Redis is full they can be removed and the counters cannot | Integration test: every new entry has an expiry |

## Capacity

- Real calls are capped at 30 a day, so at most 30 real searches or links are stored in a day.
- Redis has 80 MB for data. In the worst case of NFR16.3, about 80 to 100 searches fit; with the usual 50 offers and short tokens, about 1,000. When it is full, the entries closest to expiring go first, and the traveler searches again.
- The first real calls measure token length, number of itineraries and stored size (WF5), and this section is corrected if they differ.

There is no growth plan or automatic scaling in this intent; AWS sizing belongs to phase 5.

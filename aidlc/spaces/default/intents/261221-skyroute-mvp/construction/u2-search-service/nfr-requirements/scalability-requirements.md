# Scalability Requirements - u2-search-service

Inputs: `construction/u2-search-service/functional-design/functional-spec.md` and `rules.md` (BR4.3, BR5.1), `inception/requirements-analysis/requirements.md` (NFR16, NFR17), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-requirements-questions.md`.

| ID | Requirement | Target | Verification |
| --- | --- | --- | --- |
| NFR16.3 | Searches at once | 20 different searches at once, measured at the gateway with the stub answering after 1.5 s, all answer `200` within 3.8 s, with the daily cap raised for the check. The gateway allows 50 connections to this service, up from 10 | Local script |
| NFR16.4 | Instances | One in this intent. The service keeps no state in memory except read-only reference data, so more instances could share one Redis without a design change | Review; the quota test runs with two service contexts on one Redis |
| NFR16.5 | Stored results | Each expires after 30 minutes; one entry is at most 1 MB, and a larger one is not stored (BR4.5 applies) | Integration test |
| NFR16.6 | Redis full | Redis has a maximum of 80 MB for data and removes only entries that expire, those closest to expiry first. Only stored results expire; counters have no expiry, so they can never be removed | Testcontainers test that fills Redis and then reads the counters |
| NFR17.4 | Counter growth | One entry per provider holds all its counters. When reserving, the service removes days older than yesterday and months older than the previous one, so the entry never has more than 7 counters | Integration test across a day and a month change |

## Capacity

- Real calls are capped at 30 a day per provider, so at most 30 real answers are stored in a day. Simulated searches are the larger load.
- An estimate of 50 offers at about 1 KB each gives 50 KB an entry. About 1,000 entries then fit in 50 MB of the 80 MB, far above what one local user makes in 30 minutes. The estimate is checked against the stub data in code generation.

There is no growth plan or automatic scaling in this intent; AWS sizing belongs to phase 5.

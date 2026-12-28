# Performance Requirements - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF1, WF2, WF5, WF6) and `rules.md` (BR1.2, BR1.4, BR7.3, BR9.1 to BR9.4), `inception/requirements-analysis/requirements.md` (NFR1, NFR2), `inception/contract-design/contract-summary.md` (C1, C2, C8), `nfr-requirements-questions.md` Q2 and Q3.

The targets of U2 and U3 for stored searches, airport suggestions, offer details and booking links stay in force. "New" means that Ignav and SerpApi were really asked, at their stand-ins.

## Targets

| ID | Requirement | Target | How it is measured |
| --- | --- | --- | --- |
| NFR1.1 | New one-way search at the gateway, 10 travelers at once, 50 offers from each site | p95 under 5 s | k6, at least 200 searches, Ignav simulated at 3.6 s and SerpApi at 1 to 2 s |
| NFR1.2 | New round-trip search, same load | p95 under 10 s | k6, at least 200 searches, Ignav simulated at 7.6 s |
| NFR1.3 | The same two targets while SkyRoute Air fails every call | Same as NFR1.1 and NFR1.2 | k6, the same number of searches again |
| NFR1.4 | Longest time to answer any search | 13.1 s at the service, a retry included; the gateway gives up at 13.5 s | Integration test: Ignav never answers; a second one: Ignav fails after 1.9 s and its retry never answers; each use of Redis is delayed by 150 ms |
| NFR1.5 | Limit of each site | Ignav 12.3 s, SerpApi and SkyRoute Air 4 s, connection, wait and retry included | Integration tests with delays just over each limit |
| NFR1.6 | Asking the sites at the same time | A search takes as long as its slowest site, never the sum | Integration test: three sites at 1 s each answer in under 2 s |
| NFR1.7 | SkyRoute's own work on a new search, gateway and network included | p95 under 200 ms with 50 offers from each site and 10 travelers at once | k6, for each search: its whole time at the gateway minus the largest `latencyMs` of a site in the same answer. Both numbers are kept with the results |
| NFR1.8 | Rare failure seen in U2 | 70 rounds of 20 new searches at once: none fails, and Ignav's part is never more than 1 s over its simulated time | k6, complete run |
| NFR2.1 | Stored search at the gateway, SkyRoute Air answering live in 100 ms | p95 under 300 ms with 10 travelers at once | k6, at least 500 searches |
| NFR2.2 | Largest answer | A stored search with 200 offers from each site answers in under 1 s; informative, it does not decide the targets | One k6 step of the complete run |
| NFR2.3 | Details of a SkyRoute Air offer, asked live | p95 under 300 ms over 100 calls with the stand-in at 100 ms; at most 4.5 s when it does not answer | Local script; integration test for the limit |
| NFR2.4 | Measuring at the gateway | Adds no wait: the body of a search is neither read nor held back | Gateway test with an answer sent in two parts |

## Where the load test runs

| ID | Requirement | Target |
| --- | --- | --- |
| NFR1.9 | Short version | About 2 minutes in `e2e.yml` on every pull request that starts the stack, inside the job's limit of 20 minutes: 200 stored searches, 100 new one way, 100 new round trip, one round of 20 at once |
| NFR1.10 | Complete version | About 15 minutes on the local stack, before U7 is merged and again after U6 and U5; the result is written in the pull request and in the README of the load test |
| NFR1.11 | A missed target on GitHub | Fails the check and blocks the pull request. The measured times are kept with the run. It is started again by hand if it looks like noise; it never repeats itself and a target is never lowered (Q3) |

## Margins

| Part | One way | Round trip |
| --- | --- | --- |
| Ignav, simulated | 3.6 s | 7.6 s |
| Left for the adapter, the service, Redis and the gateway | 1.4 s | 2.4 s |

The simulated times are fixed, so these runs prove what SkyRoute adds, not how fast the real Ignav is. Real times are collected by the gateway measurement (NFR11.6).

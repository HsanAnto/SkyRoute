# NFR Design - u7-multi-provider-search - Questions

Inputs read: `construction/u7-multi-provider-search/nfr-requirements/` (all files and the reviews), `construction/u7-multi-provider-search/functional-design/` (all files), `inception/contract-design/contract-summary.md`, the code and settings of `search-service` and `api-gateway`, the Redis scripts, `infra/docker-compose/docker-compose.yml`, `e2e.yml` and the check scripts.

Already settled and not asked again: Resilience4j for the circuit breaker, our own code for the retry; one client for the three sites; 384 MB heap in a 704 MB container; answers read one offer at a time and at most 2 MB; k6; one new dashboard; three spikes first.

## Q1. [Architect] The open point on the memory test

The second review passed the requirements and left one minor point. The test with the largest answers (20 searches at once, 200 offers from each site) could pass without proving anything: a search also counts as answered when a site timed out or its answer was refused.

A. Correct it now: in that test all three sites must answer with their 200 offers, not from store, and each answer must be at least 1.8 MB. The stand-ins of SerpApi and SkyRoute Air send that size; the Ignav adapter sends the largest it can produce, and its size is measured
B. Leave the requirement as it is and carry the point into the code plan
X. Other (please specify)

[Answer]: A. Correct it now: in that test all three sites must answer with their 200 offers, not from store, and each answer must be at least 1.8 MB. The stand-ins of SerpApi and SkyRoute Air send that size; the Ignav adapter sends the largest it can produce, and its size is measured

## Q2. [Operations engineer] Which stack the complete load test uses

The complete test makes about 2,200 simulated searches. On your normal stack they would mix with your real searches on the dashboard, remove your stored results, and any simulated call that is lost halfway would stay counted in your real Ignav counter.

A. A stack of its own, with empty data, started and removed by the script. Your counters, stored results and measurements are never touched, and it ignores your `.env`, so real calls cannot be on. Your normal stack must be stopped meanwhile, because both use the same ports and memory
B. Your normal stack. Nothing to stop, but the three effects above are real
X. Other (please specify)

[Answer]: A. A stack of its own, with empty data, started and removed by the script. Your counters, stored results and measurements are never touched, and it ignores your `.env`, so real calls cannot be on. Your normal stack must be stopped meanwhile, because both use the same ports and memory

## Ambiguity check

- Q1: the 1.8 MB is asked of the two stand-ins, whose size we choose. For Ignav the adapter decides, so its size is measured and written down, not required.
- Q2: the script never stops your normal stack. When it is running, the script stops itself and says what to do. At the end it removes only its own stack and data.
- Q2 and GitHub: the short test there runs on the stack of the check itself, which starts empty and has no `.env`.
- Q2 and the rule that counters are never cleared for a run: still true, because the test has its own empty counters.

## Consolidated Summary Confirmation

- Three sites at once: each site is asked on its own thread, with its own time limit, circuit breaker and 50 places. The search waits for the three and answers once. An unexpected error in one site becomes `ERROR` for that site only.
- Order for each site: stored result, circuit breaker, free place, reservation, call. If a later step stops the call, the earlier ones are given back.
- Circuit breaker: Resilience4j, one for each site: last 10 calls, 50%, 30 s, one trial at a time. Our own rules decide what counts as a failure. The spike proves the trial that ends without a result.
- Retry: in our own code, once, after 200 ms, with a new reservation.
- Calls already used: they lower the limit that the existing Redis script receives. The script and the stored counters do not change.
- One client for the three sites: it reads offer by offer, stops at 2 MB and at 200 offers. It replaces the client that only knew Ignav.
- SkyRoute Air details: asked live, with its own check of the offer ID.
- Gateway: a filter takes the time, removes the internal header from the answer and from what the browser sends, and never waits for or reads the body.
- Dashboard: "Search across providers", with the three sites compared, the whole search time with its targets, and the allowance. The Ignav dashboard stays.
- Stand-ins: one WireMock container for SerpApi and one for SkyRoute Air, so that U6 and U5 each replace one. A switch in SkyRoute Air's makes it fail during the load test.
- Memory test: 20 searches at once, all sites with 200 offers, 1.8 MB or more from the two stand-ins, nothing from store (Q1).
- Complete load test: one script starts its own empty stack, runs the test, saves the results and removes that stack. It ignores your `.env` and refuses to start while your normal stack is running (Q2).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

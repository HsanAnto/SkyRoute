# Functional Design - u7-multi-provider-search - Questions

Inputs read: `inception/units-generation/unit-of-work.md` (U7), `unit-of-work-story-map.md` (US2.7, US3.1 to US3.5, US3.8, US3.9, US3.11), `inception/user-stories/stories.md`, `inception/requirements-analysis/requirements.md` (FR3, FR4, FR5, FR16, NFR1, NFR2, NFR4), `inception/domain-design/components.md` (SearchService), `inception/delivery-planning/bolt-plan.md` (B5), `docs/03` to `docs/07`, `contracts/openapi/public-search.yaml`, the results of phase 1 in `construction/build-and-test/`, and the code of `services/search-service/`, `services/api-gateway/` and `scripts/measure-search.sh`.

Already settled and not asked again:
- Time limits: 12.3 s for Ignav and 4 s for each other provider, everything inside the gateway's 13.5 s. One retry, only after a fast failure and inside the same limit, never after a timeout (D1).
- Every provider is WireMock in this Unit. SerpApi and SkyRoute Air have no adapter yet, so a stand-in answers in their place through the internal provider contract until U6 and U5 replace them (`bolt-plan.md`, B5). Real Ignav calls stay off.
- Answers: `COMPLETE`, `PARTIAL`, `503` when nobody answered, `200` with no offers when all were skipped for quota (FR3.3, FR3.4, D4).
- Grouping by flight, the "Cheapest" and "Fastest" tags and their ties, and a fixed order (FR5.1, FR5.2, FR5.4). "Best" is kept: the trim rule applies only when a phase runs over its estimate.
- SkyRoute Air is never stored, and the details of its offers are asked live (U2, Q2).

## Q1. [Product owner] Show the faster sites first, or give one answer when all have finished

One answer for each search means that every traveler waits for Ignav, the slowest site: about 3.6 s one way and 7.6 s round trip in the real measurements, and 12.3 s at worst. The other sites are expected in 1 to 2 s. Showing them first changes the public contract, the results page (U8) and the meaning of `COMPLETE` and `PARTIAL`, and prices, tags and order can move while the traveler reads. The backlog has progressive results as an optional story of phase 4 (F4-6).

A. One answer in phase 2. The page keeps its "Still waiting for some sites..." message. The search is built so that each site finishes on its own, which leaves F4-6 possible without a rewrite
B. Two steps in phase 2. The search answers early with the sites that have finished, and the page asks again with the search ID until the rest is there. Needs a new operation, a new status for "still searching", and stored partial searches
C. Bring F4-6 forward to phase 2: the results arrive site by site over one open connection (Server-Sent Events). The best experience and the largest change, in the contract, the gateway, U7 and U8
X. Other (please specify)

[Answer]: A. One answer in phase 2. The page keeps its "Still waiting for some sites..." message. The search is built so that each site finishes on its own, which leaves F4-6 possible without a rewrite

## Q2. [Delivery manager] Where the setting for Ignav calls already used is built (F2-10)

`IGNAV_CALLS_ALREADY_USED` is added to the lifetime counter, so that losing the Redis data never makes the count start from zero. Today Ignav has received 9 real calls and SkyRoute counts 7. The change is small and lives only in `search-service`. Nothing is at risk while real calls stay off.

A. In U7, as a small pull request of its own. U7 already changes the quota settings, from one provider to several
B. In U5 (SerpApi), together with the monthly counter, when the quota code is opened again
C. At the close of phase 2, before real calls are turned on for the demo
X. Other (please specify)

[Answer]: A. In U7, as a small pull request of its own. U7 already changes the quota settings, from one provider to several

## Q3. [Delivery manager] Where the whole search time at the gateway is built (F2-11)

The gateway would measure each search from end to end, one way and round trip apart and stored answers on their own, on the Grafana dashboard. The backlog wants it to verify the 95% targets together with the load test, and the load test belongs to U7.

A. In U7, before the load test, as a pull request of its own. The test and the dashboard can then be compared. It adds a small gateway change to U7
B. In U8, with the results page. The load test of U7 would be the only measurement until then
C. At the close of phase 2, when the three real adapters are in place
X. Other (please specify)

[Answer]: A. In U7, before the load test, as a pull request of its own. The test and the dashboard can then be compared. It adds a small gateway change to U7

## Q4. [Architect] How the gateway learns the trip type and whether the answer was stored (F2-11)

The gateway passes searches on without reading them. This applies wherever F2-11 is built.

A. `search-service` says it in a response header that the gateway reads and removes before the browser sees it. The gateway stays unaware of the search. A search with no answer from `search-service` is counted as "unknown", never dropped
B. The gateway reads the body of each search. The trip type is always known, but the gateway then depends on the search contract and still cannot tell a stored answer
C. The browser sends the trip type in a header. No work in `search-service`, but a caller can leave it out or send a wrong one, and a stored answer stays unknown
X. Other (please specify)

[Answer]: A. `search-service` says it in a response header that the gateway reads and removes before the browser sees it. The gateway stays unaware of the search. A search with no answer from `search-service` is counted as "unknown", never dropped

## Q5. [Architect] Whether the retry may use a second call of a free allowance

The rules say that a fast failure is retried once (AC3.1.3) and that every real call that was sent counts, also when it fails (FR4.5). An error from Ignav itself has already used one call of the 1,000, so its retry uses another.

A. Always retry once, and reserve and count the second call apart. When a limit is reached there is no retry. Follows the rule as written; the limit of 30 failed calls a day bounds the cost
B. Retry only when the first call used nothing, for example when the connection was refused. Protects the allowance, but a passing error of Ignav is not retried and AC3.1.3 needs an exception
X. Other (please specify)

[Answer]: A. Always retry once, and reserve and count the second call apart. When a limit is reached there is no retry. Follows the rule as written; the limit of 30 failed calls a day bounds the cost

## Q6. [Quality engineer] What the load test must prove for the 95% targets

The targets are 5 s one way, 10 s round trip and 300 ms for a stored answer (NFR1, NFR2). Time alone can mislead: a search that fails at once, comes from the store or skips Ignav is fast and would improve the figure. The daily limit of 30 also counts simulated calls while they run, so more than 30 searches at once would skip Ignav.

A. Time and correctness together. 10 travelers at once and at least 200 new searches for each trip type, first with all sites working and then with SkyRoute Air always failing. The run fails if any search is not answered or if Ignav was skipped, stored or failed in it. Stored answers are measured apart
B. Time, and at most 1% of failed searches. Simpler, but a skipped or stored Ignav is not noticed
C. Time and correctness as in A, with one traveler at a time. The steadiest figures, but it says nothing about load
X. Other (please specify)

[Answer]: A. Time and correctness together. 10 travelers at once and at least 200 new searches for each trip type, first with all sites working and then with SkyRoute Air always failing. The run fails if any search is not answered or if Ignav was skipped, stored or failed in it. Stored answers are measured apart

## Q7. [Quality engineer] How the earlier failure of 14 of 20 searches at once is checked

In U2, once in 23 rounds, 14 of 20 searches at once got `503`: the adapter reached its limit of 2 s while the stand-in should have taken 1.5 s. It never happened again and its cause is not proven; a busy computer is likely. The limit is now 12 s, so the same delay would no longer fail. It would show only as a slow search.

A. 70 rounds of 20 new searches at once, about 6 minutes. Every search must succeed, and a round where Ignav's part takes over 1 s more than the simulated time fails too, with the times of each service kept to find the cause. If the failure still came once in 23 rounds, 70 rounds would show it with 95% probability
B. One round of 20 in each run of the load test. Quick, but a failure this rare would almost always be missed
C. No special check. The failure is recorded as explained by the old 2 s limit, without proof
X. Other (please specify)

[Answer]: A. 70 rounds of 20 new searches at once, about 6 minutes. Every search must succeed, and a round where Ignav's part takes over 1 s more than the simulated time fails too, with the times of each service kept to find the cause. If the failure still came once in 23 rounds, 70 rounds would show it with 95% probability

## Q8. [Quality engineer] Where the load test runs

The team practices ask CI to run every test level before a merge, and load is one of them. The end-to-end workflow takes about 5 of its 20 minutes. The complete test (Q6 and Q7) is estimated at 15 minutes, and the computers of GitHub are shared, so their times vary more.

A. Both. A short version of about 2 minutes, with the same targets, on every pull request that starts the stack; the complete test on the local stack before U7 is merged, and again after U6 and U5 bring the real adapters
B. The complete test on every pull request. Nothing depends on a person, but the workflow takes about 20 minutes and needs a longer limit
C. Only on the local stack, with the results recorded. Needs an exception to the team practice
X. Other (please specify)

[Answer]: A. Both. A short version of about 2 minutes, with the same targets, on every pull request that starts the stack; the complete test on the local stack before U7 is merged, and again after U6 and U5 bring the real adapters

## Ambiguity check

- Q5 and D1: the retry gets only the time that is left of its provider's limit, so a search never takes longer because of it.
- Q6 and the circuit breaker: with SkyRoute Air always failing, its status is `ERROR` first and `CIRCUIT_OPEN` once the breaker opens. The load test accepts both.
- Q3 and `unit-of-work.md`: U7 now also changes `api-gateway`. The Unit definition and the bolt plan are updated with F2-10 and F2-11.
- Q6 and `docs/06`: the document names the chaos mode of SkyRoute Air, which arrives in U6. Until then its stand-in answers with errors, and the complete test is repeated with the real one (Q8).
- No contradiction was found between the answers.

## Consolidated Summary Confirmation

- Results: one answer for each search, when every site has finished or reached its limit. Each site runs on its own, so progressive results stay possible in phase 4 (Q1).
- F2-10 is built in U7 as its own pull request. `IGNAV_CALLS_ALREADY_USED` (default 0) is added to the lifetime count in the limit check, the 90% cut-off and the metric; an invalid value stops the start (Q2).
- F2-11 is built in U7 before the load test, as its own pull request (Q3). `search-service` sends the trip type and whether the answer was stored in a header that the gateway removes; without that header the search counts as "unknown". "Stored" means that every site that can be stored was; SkyRoute Air is always live (Q4).
- Retry: once, only after a fast failure and in the time left, with its own reserved and counted call; none when a limit is reached (Q5).
- Load test: 10 travelers at once, at least 200 new searches for each trip type, with all sites working and with SkyRoute Air failing. 95% under 5 s one way, 10 s round trip and 300 ms stored, and every search answered with a new Ignav result (Q6).
- The 14 of 20 failure: 70 rounds of 20 new searches at once, none failed, and Ignav's part at most 1 s over the simulated time (Q7).
- Where: about 2 minutes on pull requests; the complete test locally before U7 is merged and again after U6 and U5 (Q8). Every provider is WireMock and real Ignav calls stay off.
- Proposed here, not asked: a site's circuit breaker opens when at least half of its last 10 calls failed or timed out, and tries again after 30 s. Quota skips do not count. Booking links are not retried and do not use the breaker.
- Proposed here, not asked: "Best" weighs price 60%, duration 30% and stops 10%, all configuration, and is the default order.
- Proposed here, not asked: each other site of a grouped flight appears once, with its cheapest price and its own offer ID, a new optional contract field, so that its "Book on..." button works.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

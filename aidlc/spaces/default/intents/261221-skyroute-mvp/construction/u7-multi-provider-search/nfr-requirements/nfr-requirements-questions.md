# NFR Requirements - u7-multi-provider-search - Questions

Inputs read: `construction/u7-multi-provider-search/functional-design/` (`functional-spec.md`, `rules.md`, `entities.md`, and its reviews), `inception/requirements-analysis/requirements.md` (NFR1 to NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), the quality requirements already met by `search-service` and the Ignav adapter, `docs/06-non-functional-requirements.md`, the current Compose stack and `e2e.yml`.

Already settled and not asked again:
- Speed: 95% of new searches under 5 s one way and 10 s round trip, stored searches under 300 ms, also with one site failing; every search ends within 13.1 s. How the load test proves it (functional design Q6 to Q8).
- Retry, circuit breaker, time limits, and what counts for a free allowance (functional design Q5 and its rules).
- 384 MB heap for each service, all container limits together under 8 GB; coverage 80% domain and 70% overall.
- No login for search, no alerts and no availability target: the stack runs on demand on a laptop.
- Real Ignav calls stay off; every provider is a WireMock stand-in in tests.

## Q1. [Architect] The open points of the design review

The second review found the design ready and left one major and four minor points. The major one: the load test asks for a flight sold by all three sites, but the real SkyRoute Air (U6) sells only its own invented flights, so after U6 the test would always fail and block pull requests.

A. Fix all five in the design now. The load test asks for a flight sold by both Ignav and SerpApi. A connection lost halfway counts as a failure and is retried when it was fast. An offer with an unusual flight number stays as its own card instead of being dropped. The design says plainly that a call that was sent stays counted, and that only one search at a time tries a site that was left alone
B. Fix only the load test point now and carry the other four into the code plan
C. Leave the design as it is and carry all five into the code plan
X. Other (please specify)

[Answer]: A. Fix all five in the design now. The load test asks for a flight sold by both Ignav and SerpApi. A connection lost halfway counts as a failure and is retried when it was fast. An offer with an unusual flight number stays as its own card instead of being dropped. The design says plainly that a call that was sent stays counted, and that only one search at a time tries a site that was left alone

## Q2. [Quality engineer] How many offers the stand-ins return in the load test

Today the stand-ins return 2 to 3 offers for most routes. The real Ignav returned 9, 33 and 50. With very small answers, grouping, scoring and sending cost almost nothing, so the test would look better than reality.

A. 50 offers from each site, up to 150 in a search, with some flights shared between Ignav and SerpApi. This is the largest real answer seen so far. The limit of 200 for each site is tested once, apart from the targets
B. 200 offers from each site, up to 600 in a search. The worst case allowed, but far from real answers, and heavier for GitHub's machines
X. Other (please specify)

[Answer]: A. 50 offers from each site, up to 150 in a search, with some flights shared between Ignav and SerpApi. This is the largest real answer seen so far. The limit of 200 for each site is tested once, apart from the targets

## Q3. [DevOps engineer] When the short load test misses a speed target on GitHub

GitHub's machines are shared, so a run can be slow without any fault of ours. A wrong or missing answer always fails the check; this question is only about speed.

A. The check fails and blocks the pull request. The measured times are kept with the run, and you start the check again by hand if it looks like noise. Nothing is hidden
B. The test repeats itself once and passes if the second run meets the targets; both results are shown. Fewer false alarms, but a real slowdown that appears only sometimes can pass
C. Speed only warns on GitHub; the complete local test decides. Never blocks by noise, but a slowdown can be merged. This changes what was agreed in the functional design (same targets on pull requests)
X. Other (please specify)

[Answer]: A. The check fails and blocks the pull request. The measured times are kept with the run, and you start the check again by hand if it looks like noise. Nothing is hidden

## Ambiguity check

- Q1: the five points are corrected in the functional design. A retry after a lost connection follows the answer already given for retries: always once when fast, reserved and counted apart.
- Q2 and Redis: the complete load test makes about 2,200 new searches in 15 minutes, which is about 4,400 stored results of 50 offers. They do not all fit in the 80 MB of Redis. That is allowed: Redis removes the stored results closest to their end first and never a counter, and the stored-search part of the test uses results made just before it.
- Q2 and the size of an answer: `search-service` accepts at most 200 offers and 5 MB from each site. Three answers of 5 MB in 20 searches at once would not fit in 384 MB, so the limit for each answer goes down to 2 MB, which is still far above 200 offers.
- Q3 and the job: `e2e.yml` takes about 5 minutes of its 20, so the short load test of about 2 minutes fits.

## Consolidated Summary Confirmation

- Speed: 95% of new searches under 5 s one way and 10 s round trip, stored searches under 300 ms, also with SkyRoute Air failing. Every search ends within 13.1 s at the service. The service's own work stays under 200 ms with 50 offers from each site.
- Load: 10 travelers at once for the targets, and 70 rounds of 20 searches at once without a failure. Each stand-in returns 50 offers, some shared between Ignav and SerpApi; 200 from each site is tested once, apart (Q2).
- Short load test on GitHub: a wrong answer or a missed speed target fails the check and blocks the pull request. The times are kept with the run, and you start it again by hand if it looks like noise (Q3).
- Memory: 384 MB heap for `search-service` with three sites and 20 searches at once. An answer over 2 MB from one site is refused, down from 5 MB. All containers together, the new stand-ins included, stay under 8 GB.
- Failure: any one site down, slow or answering badly leaves the other two in the answer. Without Redis, SkyRoute Air still answers and no call with a limit is made. One site never uses the places of another: each has its own 50.
- Retry: one, after a short wait of 200 ms, so that a site that is restarting has a chance.
- Allowance: tests prove that a retry reserves its own call, that with one call left there is no retry, and that calls already used count in the 90% limit.
- Security: the new internal header never reaches the browser, and a header sent by the browser is ignored. No login, no personal data and no provider key in this service, as before. The load test stops when real calls are on.
- Measurements: for each site the time, results, retries, circuit state and allowance; at the gateway the whole search time by trip type and by new or stored. One new Grafana dashboard compares the three sites and shows the targets. No alerts.
- Technology: k6 for the load test, and the circuit breaker and retry of Resilience4j, all already agreed. Three small spikes come before the code: circuit breaker with retry, asking three sites at once with their time limits and traces, and k6.
- Design: the five open points of the review are corrected (Q1).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

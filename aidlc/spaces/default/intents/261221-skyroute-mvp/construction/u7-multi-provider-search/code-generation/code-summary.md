# Code Summary - u7-multi-provider-search

Plan: `code-generation-plan.md` (approved; all 22 steps done). Test instructions: `unit-test-instructions.md`. All results are of 2026-12-28, with every site simulated and real Ignav calls off.

**Not proven yet**

- How fast a search is with the real Ignav. The times of the load test are mostly Ignav's simulated time.
- How long the end-to-end job on GitHub takes. Its limit is 20 minutes, and only the pull request shows whether 5 are left. The changed workflows, Trivy and SonarCloud run only there.
- Whether virtual threads in the HTTP client would save memory. The trial was denied by a safety check and was not repeated.

## What was built

| Part | Pull request | Result |
| --- | --- | --- |
| 1 | Calls already used (F2-10), with the three spikes and four learning notes | `IGNAV_CALLS_ALREADY_USED` is added to the lifetime counter in the 90% cut-off, the metric and the README. Nothing is written to Redis |
| 2 | Search of several sites (F2-3, F2-4, F2-5) | Three sites asked at once, each with its own time limit, one retry after a fast failure and a circuit breaker. One card for each flight, other sites on it, three tags, best first. SkyRoute Air asked live, details included. Two stand-ins in Compose |
| 3 | Whole search time (F2-11) and dashboard | Spans, metrics and log line for each site and call. The internal header `X-Search-Summary`, removed by the gateway, which measures each search. Grafana dashboard "Search across providers" |
| 4 | Load test | k6 with nine steps on a stack of its own, `complete` and `short`, eight safety steps before the first search, a check of memory after every step, and the short run in `e2e.yml` |

## Spikes (run before any production code)

| Spike | Outcome | Contradicts the design |
| --- | --- | --- |
| Circuit breaker with retry | One trial among 50 threads in 500 of 500 rounds. The library alone gets late calls wrong, so our code checks the state under a lock. It needs a clock that never goes back | No |
| Three sites at once | Limits, cancelled calls, places, trace and correlation ID hold with 20 searches at once. When the waiting thread is stopped, our code must cancel the call itself | No |
| k6 | One script holds 10 travelers and 20 at once. Three traps are avoided: 6 connections for each address, a cut run that passes, usage reports | No |

## Key decisions

- **Circuit**: one Resilience4j `CircuitBreaker` for each site behind the port `CircuitPort`. A pass ends once, as good, failed or given back.
- **Retry in the application layer** (`AskSite`), because each attempt reserves and settles its own call.
- **One client for every site** (`ProviderClient`), which reads an answer one offer at a time and stops at 2 MB. CI found that a connection could stay half open for up to 3 s. The first fix, a client for each call, filled the heap in the complete load test, so `RenewableHttpClient` now replaces the shared client only after a call that ended early (`docs/learning/phase-2-three-sites-at-once.md`).
- **Grouping by the flight number the ticket is sold under**. An offer with an unusual form is shown but never grouped.
- **The guard of the HTTP client is as long as the longest limit of any call of the site**, so a link lookup at SerpApi keeps its 6.3 s although a search there has 4 s. `SiteLimitsIntegrationTest` failed with a `503` before this was fixed.
- **Metrics of active sites start at 0**, because Prometheus does not see the increase of a series that appears with its first value.
- **`MALLOC_ARENA_MAX=2` in the image of `search-service`**. The first complete load test met every time target, but the service was at its whole 704 MB. The C library kept about 90 MB more than the design counted, in pools that grow with the processors (20 here).
- **Memory rule of the load test**: a hit of the limit counts as caused by own memory when memory went to disk or the process held 90% of the limit or more.

## Measured values

Complete load test of 2026-12-28, 20:22 UTC. No search failed. The last run, after the limits and the HTTP client changed, is under "Known limits".

| Requirement | Measured | Target |
| --- | --- | --- |
| New one way (NFR1.1) | p95 3,686 ms | under 5,000 ms |
| New round trip (NFR1.2) | p95 7,658 ms | under 10,000 ms |
| Both with SkyRoute Air failing (NFR1.3) | p95 3,652 and 7,646 ms | the same |
| SkyRoute's own work (NFR1.7) | p95 at most 25 ms | under 200 ms |
| 70 rounds of 20 at once (NFR1.8) | 1,400 good; slowest round the first, 3,708 ms, with a slowest search of 3,706 ms | none fails, Ignav at most 4,600 ms |
| Stored (NFR2.1) | p95 127 ms | under 300 ms |
| Largest stored answer (NFR2.2, informative) | p95 129 ms | under 1,000 ms |
| Live details of SkyRoute Air (NFR2.3) | p95 117 ms | under 300 ms |
| Largest load on memory (NFR16.8) | 20 good; Ignav's largest answer 1,497,146 bytes from the stand-in, 939,048 from the adapter | no swap, no restart |

| Container | Highest memory | Heap used | Swap, times at the limit |
| --- | --- | --- | --- |
| `search-service` | 673 of 704 MB | 274 of 384 MB | none, 0 |
| `api-gateway` | 302 of 512 MB | 53 of 384 MB | none, 0 |

`short` passed too, on its own stack (19:10 UTC, before the memory fix): p95 3,658 ms one way, 7,720 ms round trip and 148 ms stored.

## Test results

Every command of `unit-test-instructions.md` was run; the complete load test was run by the coordinator. Command 6 and `verify.sh` ran again after the last change, the guard of the HTTP client. The others ran before it, and the load test does not look up links.

| Command | Result |
| --- | --- |
| 1: chosen classes of `search-service` | 660 passed, before 15 cases were added to `ThreeSitesIntegrationTest`; those ran alone and with command 6 |
| 2: chosen classes of `api-gateway` | 103 passed |
| 3: `StandInAnswersTest` | 27 passed |
| 4: domain and application of `search-service` | 439 passed |
| 5: domain of `api-gateway` | 52 passed |
| 6: `search-service`, formatting, all tests, coverage | 850 passed. Lines 97.3%, domain 97.8% |
| 7: the same for `api-gateway` | 150 passed. Lines 97.1%, domain 98.2% |
| 8: the same for `provider-ignav` | 369 passed. Lines 97.3%, domain 99.0% |
| Frontend: tests with coverage, lint, formatting, types | 346 passed. Lines 97.2%. Clean. No frontend file was changed |
| 9: `scripts/test-require-stand-in.sh` | All cases passed |
| 10: `scripts/test-load-test.sh` | 63 of 63, in 3 min 55 s; 5 min 9 s in an earlier run |
| 11: `scripts/verify.sh` on the running stack | All checks passed, in 1 min 37 s. 23 of 24 dashboard queries have data; the other is expected to have none |
| Playwright on the running stack | Start check 5 passed; 54 passed in Chromium, Firefox and the measurements |
| 12: `scripts/measure-search.sh` | Every target met. Stored search p95 127 ms, airports 7, offer details 7, known link 6, 20 at once at most 1,610 ms, 200 offers p95 126 ms, adapter at most 45 ms |
| 13: `scripts/load-test.sh complete` | Everything passed |

Command 6 failed once with compile errors, because a test file was edited while Maven was compiling it. It was repeated.

Each safety and memory check of the load script was taken out once in a copy, 43 in all, and its test failed each time.

**Tests removed, with what proves the same**

| Removed | Replaced by |
| --- | --- |
| `IgnavProviderClientTest` | `ProviderClientTest`, all cases kept; the size limit is now 2 MB |
| Old `SearchFlightsTest` | Cases of one site in `AskSiteTest`, the others in the new `SearchFlightsTest` |
| `OfferTest`: two cases about the order by price | `BestScoreTest`: the order of equal scores, and prices compared after rounding |
| `RequestBookingLinkTest`: SerpApi's ID not found | The same case for SkyRoute Air, and a site that is switched off |

## Not executed in this stage

| What | Reason |
| --- | --- |
| The changed workflows, Trivy, SonarCloud | They need the pull request. `actionlint` is not installed; the workflows were read with a strict YAML reader and their path patterns tried |
| `short` on the stack of the job on GitHub | The same. Here it ran on its own stack |
| A search with the real Ignav | Needs the owner's key and uses the free allowance |
| Counters of the normal stack before and after a load test (NFR17.8) | Not compared for a real run. The script test proves that only the load stack is touched |

## Known limits

- **Memory limits were raised after the last complete load test**, as the owner decided, to leave at least 15% free: `search-service` 832 MB (it needed 679), Ignav's stand-in 512, the other two 448, Grafana 384. The three stand-ins have a fixed heap of 288 MB. With them, `verify.sh`, `measure-search.sh` and `test-load-test.sh` passed, and the 20 answers of 5 MB took Ignav's stand-in to 394 MB without swap. The complete load test passed with these limits on 2026-12-29 (UTC): `search-service` needed at most 704 of 832 MB and `provider-ignav` 415 of 512, without swap or a restart; the times are in `tests/load/README.md`. Look at the values again after U5 and U6.
- `scripts/test-load-test.sh` takes 4 to 5 minutes on Windows. Its time on GitHub is unknown and counts in the job's 20 minutes.
- On this computer (cgroup version 1) earlier swap is seen only when memory and swap together passed the limit by more than 16 MB.
- 70 rounds without a failure do not prove that a rare failure is impossible.
- The circuits are kept in memory: a restart closes them, and more copies of the service would each have their own.
- SerpApi and SkyRoute Air are stand-ins until U5 and U6. The page shows neither the other sites nor the tags until U8.
- A running Grafana on Docker Desktop for Windows does not notice a new dashboard file. It has to be restarted.
- Grafana and Ignav's stand-in swapped on the normal stack with their earlier limits of 256 and 384 MB. The load test does not measure Grafana. With 384 MB its programs use about 246 MB, but a new container still reaches its limit while it starts, with copies of files, and 8 MB went to swap.

## Deviations from the plan and design

**Code**

- `RetrySettings` is an object of its own, not part of `ProviderProfile`, and `Sleeper` an interface of its own. All sites share one time limit for links, `PROVIDER_LINK_TIMEOUT_MS`.
- `SearchEnding` is an extra domain type of the gateway, written test-first. Any status that is not 200, 503 or 4xx counts as unknown and not answered.
- An unexpected error inside a call has the outcome `UNEXPECTED` and no longer counts as a lost connection.
- The working state of SkyRoute Air's stand-in is called `Started`; WireMock refuses other names.

**Dashboard and checks**

- "Inside the target" is four panels, each with its number of searches.
- `verify.sh` also makes a round trip, because the queries of the dashboard need one.

**Load test**

- The answers of the stand-ins are WireMock templates, always with the same flights. The large ones come from `large-answers.pl`.
- WireMock keeps no request log here, so the time of a stand-in in a failed search comes from the adapter's log line and the trace.
- `container-memory.sh` and the memory rules after every step were added after the first complete run. The rule about 384 MB of heap is the same for the three services, although the heap of the adapter is limited to 256 MB.

**Tests**

- `onlyBogotaToBarcelonaHasOffers` is now `fromBogotaOnlyBarcelonaHasOffers`. Test clients wait up to 15 s for the slow stand-ins; no limit of the product changed.
- `ServiceTest` lets the circuit observe 10,000 calls, so that the tests of a class do not affect each other. The real value is tested in `SiteCircuitTest` and `WholeServiceTest`.
- In the last step `anyFaultOfOneSiteLeavesTheOffersOfTheOtherTwo` was added: five faults at each of the three sites, as NFR4.1 asks. A refused connection is tested at the client, and by `verify.sh` with the adapter stopped.
- There are far more tests than the planned 190, because each row of a table counts as one.

**Way of working**

- Many edits of part 2, a few of part 1 and one rename of part 4 were made with scripts instead of the file tools.

## Files of each pull request

`target/u7/part-1.patch` to `part-4.patch`, which Git ignores, hold the four parts. Applied in order on commit `b2589f1` they give the present files outside `aidlc/`. The patches decide; this table is an overview.

| Part | Files |
| --- | --- |
| 1 | `domain/ProviderProfile`, `RedisQuotaAdapter`, `QuotaGauges` and their tests; four notes `docs/learning/phase-2-*.md`; the setting in Compose and `.env.example` |
| 2 | `contracts/`; in `search-service`: `adapters/out/circuit/`, `adapters/out/http/`, `adapters/out/redis/` (stored results), `AskSite` and the use cases, the domain types for grouping, score and tags, `config/`, `pom.xml`, the heap in the `Dockerfile`; `wiremock/serpapi/` and `wiremock/skyroute-air/` without the load files; `measure-search.sh`; `docs/02`, `docs/04`, `docs/05` |
| 3 | The four new classes of `api-gateway`, its `application.yml` and README; `SearchTelemetry`, `CircuitState`, `SearchController`, `ProblemAdvice`; `search-across-providers.json` |
| 4 | `tests/load/`, `scripts/load-test.sh`, `scripts/test-load-test.sh`; the files with `load` in their name in `wiremock/`; `StandInAnswersTest`; `e2e.yml`, `.gitignore`, `docs/09`; `MALLOC_ARENA_MAX` in the `Dockerfile` |

These files change in more than one part, and the patches split them:

| File | Parts |
| --- | --- |
| `docs/07-backlog.md` | 1, 2, 3 |
| `docs/03-providers.md`, ADR 0007, `.env.example`, `provider-ignav/README.md`, `application.yml` and `application-aws.yml` of `search-service` | 1, 2 |
| `docs/04-api-contracts.md`, `scripts/verify.sh`, `AskSite`, `SearchFlights` and other classes of the search with their tests | 2, 3 |
| `docs/08-infrastructure.md` | 2, 3, 4 |
| `docs/06-non-functional-requirements.md` | 3, 4 |
| `docker-compose.yml` | 1, 2, 4 |
| `ci-search-service.yml`, `Dockerfile`, `StandInFilesTest` | 2, 4 |
| `infra/docker-compose/README.md`, `search-service/README.md` | 1, 2, 3, 4 |

**Each part checked on top of the ones before it**, in a folder of its own, with formatting, all tests and coverage:

| Part | `search-service` | `api-gateway` | `provider-ignav` |
| --- | --- | --- | --- |
| 1 | 552 passed | Not changed yet | Only its README changed |
| 2 | 827 passed | 79 passed (new contracts) | 365 passed (new contracts) |
| 3 | 844 passed | 150 passed | Not changed |
| 4, the present files | 850 passed | 150 passed | 369 passed |

After the change to the guard of the HTTP client, parts 2 and 3 ran only their formatting check, fast tests, architecture tests and `SiteLimitsIntegrationTest` again. All passed.

`verify.sh`, `measure-search.sh`, the frontend suite and Playwright were not run again for parts 1 to 3 alone. While building, both scripts passed at the end of part 2, and `verify.sh` and Playwright at the end of part 3.

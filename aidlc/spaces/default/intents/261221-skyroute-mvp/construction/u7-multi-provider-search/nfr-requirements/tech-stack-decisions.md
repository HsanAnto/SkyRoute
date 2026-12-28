# Tech Stack Decisions - u7-multi-provider-search

Inputs: project Tech Stack and ADR 0005, ADR 0002, ADR 0007, `construction/u7-multi-provider-search/functional-design/functional-spec.md` and `rules.md`, `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md`, `inception/delivery-planning/bolt-plan.md` (B5 spikes), `nfr-requirements-questions.md`. k6 is part of the affirmed testing practices and Resilience4j of the Tech Stack, so no new ADR is needed.

| Area | Choice | Why | Alternative not taken |
| --- | --- | --- | --- |
| Circuit breaker | Resilience4j, one for each site, counting the last 10 calls | Tech Stack; already used for the time limit | Own implementation: more code to prove |
| Retry | At most one, after 200 ms, decided in the application layer, because each attempt needs its own reservation (BR1.5) | A retry hidden around the HTTP call could not reserve again | Resilience4j retry around the call: it would spend a call that nobody reserved |
| Asking three sites at once | The concurrency tools of Java 25 that are final, with one task for each site; the exact form is chosen in the spike | No new library | Reactive programming in `search-service`: another way of working only for this. Preview features of Java: not final |
| Calls to a site | One client for all three behind the internal contract C2, configured for each site | The three answer the same contract; a site differs only in settings | One client class for each site: three copies of the same code |
| Whole search time | Micrometer in `api-gateway`, in a filter | Already there; the gateway sees the whole search | Measuring in the browser: it would need a new endpoint |
| Dashboard | Grafana, as a file in the repository | Already there | - |
| Stand-ins for SerpApi and SkyRoute Air | WireMock, as for Ignav, following C2, with 50 offers from fixed files | Same tool; replaced by the adapters in U6 and U5 | A small service of its own: code to throw away |
| Load test | k6 in a container, scripts in `tests/load/`, started by one script in `scripts/` | Team practice; runs the same locally and on GitHub with nothing to install | Gatling or JMeter: not in the agreed tools |
| Failing SkyRoute Air | A switch in its stand-in, turned on and off by the load test | U6 brings the real chaos mode, which then replaces it | - |

## Spikes before production code

Each has a note in `docs/learning/` with its result (learning plan of B5):

| Spike | Question it answers |
| --- | --- |
| Circuit breaker with retry | Does it follow the states of the design, above all one trial at a time, a trial that ends without a verdict, and late calls that must not count? If the library cannot do one of them, where does our own code start? |
| Three sites at once | Do the time limits, the cancelled calls, the correlation ID and the trace hold when three calls run together, and is every thread and connection given back? |
| k6 | Can one script keep 10 travelers and 20 at once, check each answer, name the search that failed and stop with an error when a target is missed? |

The bolt plan also names a spike for the flight fingerprint. The fingerprint has existed since U2, so grouping gets its note in `docs/learning/` but no spike; k6 takes its place, because it is new to the project.

## To verify before use

- What the Resilience4j version already in use does when a trial call is ignored by the circuit: the permission of the trial must be given back.
- The memory the stand-ins need for 50 offers in each answer with 20 searches at once. The stand-in of Ignav already uses 341 of its 384 MB.
- That the k6 version chosen runs on the GitHub machine and on Docker for Windows without special rights.

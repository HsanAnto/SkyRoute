# NFR Requirements - u3-provider-ignav - Questions

Inputs read: `construction/u3-provider-ignav/functional-design/` (`functional-spec.md`, `rules.md`, `entities.md`, and its reviews), `inception/requirements-analysis/requirements.md` (NFR1 to NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), the quality requirements already met by `search-service`, the current settings of the three services and Compose, and Ignav's public documentation.

Already settled and not asked again:
- Search: `search-service` waits 3 s for the adapter; the gateway gives up at 4 s; each use of Redis is limited to 200 ms.
- Links share the lifetime, daily and failed-call limits with searches; no retry or circuit breaker before phase 2.
- 384 MB heap (NFR16); coverage 80% domain and 70% overall (NFR12); no alerts and no availability target.
- Real calls are off by default, the key is read from `IGNAV_API_KEY` only, and tests use WireMock only.

## Q1. [Architect] How long to wait for Ignav

Ignav does not publish how fast it answers. If a real answer takes longer than our limit, the traveler gets an error, the call counts as failed, and Ignav may still charge it.

A. Keep today's limits: up to 2.7 s for a search and 2.2 s for a link, inside the gateway's 4 s. They are settings, and the real-key demo measures Ignav before anyone relies on them
B. Allow 1 s more now: up to 3.7 s for a search and 3.2 s for a link, and raise the gateway to 5 s. Fewer lost calls if Ignav is slow, but a slow search takes up to 4.8 s, almost all of the 5 s target of NFR1
X. Other (please specify)

[Answer]: B. Allow 1 s more now: up to 3.7 s for a search and 3.2 s for a link, and raise the gateway to 5 s. Fewer lost calls if Ignav is slow, but a slow search takes up to 4.8 s, almost all of the 5 s target of NFR1

## Q2. [Product manager] At most 200 offers per search

A stored search is limited to 1 MB, and Ignav's booking codes can be long. The design review showed that a very large answer would not be stored, so its links would not work and repeating the search would spend another call.

A. Keep the 200 cheapest offers of each search and log how many were left out
B. Keep every offer and raise the storage limit to 5 MB per search. Nothing is left out, but Redis has only 80 MB, so about 16 very large searches would fill it
X. Other (please specify)

[Answer]: A. Keep the 200 cheapest offers of each search and log how many were left out

## Q3. [Architect] The two small notes of the design review

The second review found the design ready and left two minor points: two older documents still describe the old booking link and are missing from the list of corrections, and the design does not say what a second press gets when the first one could not even start its call (Redis down, or all 50 calls to the adapter busy).

A. Fix both in the design now: add the two documents to the list, and give the second press the same error as the first
B. Leave the design as it is and carry both into the code plan
X. Other (please specify)

[Answer]: A. Fix both in the design now: add the two documents to the list, and give the second press the same error as the first

## Ambiguity check

- Q1 and the steps in between: `search-service` must wait a little longer than the adapter, or the adapter's own answer is lost. It waits 4 s for a search and 3.5 s for a link; the adapter gives Ignav 3.7 s and 3.2 s.
- Q1 and the gateway: a search ends within 4.8 s and a link press within 4.5 s, both inside 5 s. Only the route to `search-service` changes; later routes choose their own limit.
- Q1 and NFR1 (p95 under 5 s): still met, with 0.2 s to spare in the slowest case. In phase 2 the providers are called at the same time, but the retry of F2-3 must fit in the same 4 s.
- Q1 and the approved documents: contracts C1, C2 and C8, `docs/02`, `docs/04`, `docs/05` and the READMEs state 3 s and 4 s today and are corrected in this Unit.
- Q2 confirms the limit already in the design (BR3.8).
- Q3: a second press answers `503` as the first one did, with no call.

## Consolidated Summary Confirmation

- Search time: the adapter gives Ignav up to 3.7 s, `search-service` waits up to 4 s, and any search answers within 4.8 s. The gateway's limit for this route goes from 4 s to 5 s (Q1).
- Link time: the adapter gives Ignav up to 3.2 s, `search-service` waits up to 3.5 s, and any press answers within 4.5 s. A second press waits for the first, checking every 100 ms (Q1).
- The limits towards Ignav are settings. The real-key demo measures Ignav's times; until then nothing is claimed about its real speed (Q1).
- A link already looked up answers in under 200 ms at p95 on the warm local stack, measured with the local script.
- Size: at most the 200 cheapest offers per search, with the number left out in the log (Q2). An Ignav answer over 5 MB is refused.
- Load: 20 searches at once still work, and 50 presses at once on the same offer make exactly one call to the adapter. Both are tested.
- Allowance: with one call left, a search and a link press at the same time make one call in total. With Redis down, no call is made. Failed links count towards the 30 failed calls a day.
- Safety: tests prove that the adapter does not start with an unsafe configuration, that the default Compose start makes no real call, and that the key and Ignav's booking codes never appear in logs, traces, metrics or answers to the browser. Full booking links go only to the traveler who asked, never to logs, traces or metrics.
- Links shown to the traveler are `https` only, with a public host name.
- Failure: Ignav slow, down or answering badly never makes a service hang; stored searches and known links keep answering.
- Measurements: Ignav's answer time and result, itineraries left out by reason, and link presses by result. One start-up line says whether real calls are on. The dashboard stays in phase 2.
- Technology: nothing new. The adapter keeps Spring's HTTP client with a total time limit; WireMock stubs follow Ignav's published specification.
- Design fixes: the two older documents join the list of corrections, and a second press gets the same error as a first one that could not start its call (Q3).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

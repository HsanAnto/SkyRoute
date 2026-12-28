# Reliability Design - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-requirements/reliability-requirements.md` and `tech-stack-decisions.md`, `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF1 to WF4, States) and `rules.md` (groups 1, 2, 3, 6), `inception/contract-design/contract-summary.md` (C1, C2), ADR 0007, `nfr-design-questions.md`.

## The part of one site

```mermaid
flowchart TB
  S[Stored result?] -->|yes| OK[OK from store]
  S -->|no| C[Circuit lets it pass?]
  C -->|no| CO[CIRCUIT_OPEN]
  C -->|yes| P[Free place?]
  P -->|no| E1[ERROR, pass given back]
  P -->|yes| R[Reservation?]
  R -->|limit| Q[SKIPPED_QUOTA, pass given back]
  R -->|store down| E2[ERROR, pass given back]
  R -->|yes| A[Call, tell the circuit, settle]
  A -->|fast failure| W[Wait 200 ms, circuit still closed? reserve again]
  W -->|yes| A2[Second call, tell the circuit, settle]
  W -->|no| F[First failure stays]
  A -->|any other end| END[Outcome]
  A2 --> END
```

Text fallback: a stored result ends the part. Otherwise the circuit is asked, then a place, then a reservation; if one of them refuses, what was taken before is given back. Then comes the call. After a fast failure the part waits 200 ms, asks the circuit and the allowance again, and calls once more.

- The place is kept from the first call to the end of the retry.
- What was taken is always given back at the end of the part, also after an unexpected error.

## Every end of a call

| End of the call | Outcome | Circuit | Retry | Reservation |
| --- | --- | --- | --- | --- |
| Offers, or none to offer | `OK` | good | no | Real: stays. Simulated: given back |
| No connection (refused, unknown address, 1 s to connect) | `ERROR` | failed | yes | Given back |
| Connection lost before the end | `ERROR` | failed | if fast | Stays, it may have been real |
| `5xx` that says the call was real | `ERROR` | failed | if fast | Stays |
| `502` that says nothing about a real call | `ERROR` | failed | if fast | Given back, counts as failed |
| Any other `5xx` | `ERROR` | failed | if fast | Stays |
| No complete answer in time | `TIMEOUT` | failed | no | Stays |
| Over 2 MB, unreadable, `3xx`, other site's name | `ERROR` | failed | no | Stays; for a `3xx` given back and counted as failed |
| Offers, none usable | `ERROR` | failed | no | As for `OK` |
| `4xx` | `ERROR` | not counted | no | Given back, counts as failed |
| Unexpected error in the service, or stopped | `ERROR` | not counted | no | Stays when a call was started, otherwise given back |

"Fast" is within 2 s of the start of the first call. SkyRoute Air has no reservation, so the last column does not apply to it. Today a `4xx` and a `5xx` have the same reason in the code; they get two.

## Circuit breaker (NFR4.3, NFR4.4)

Resilience4j, one for each site, all with the same settings:

| Setting | Value |
| --- | --- |
| Calls looked at | The last 10, and none is judged before there are 10 |
| Opens at | 50% failed |
| Stays open | 30 s, then the next search tries; no timer changes it by itself |
| Trials at once | 1, with no limit of time for the trial state |

The application does not know the library. It sees a circuit that gives a **pass** or nothing. A pass says whether it is the trial, and it ends in one of three ways: good, failed, or given back.

- **One trial**: taking the pass is one step that two searches cannot both make.
- **Never stuck**: a pass that nobody ended is given back when the part ends. For a trial, the next search may then try.
- **Late calls**: a pass from a closed circuit that ends when the circuit is no longer closed changes nothing. The library would count it, so our code checks first. The check and the count happen under one short lock for each site, with no waiting inside.
- **Retry**: it asks for a new pass after the wait and only from a closed circuit. So a retry is never the trial, and it does not call a site whose circuit another search opened meanwhile.

The spike proves these four with the library before they are used. If giving back a trial does not work as expected, the count of trials moves to our code and the rest stays.

## Retry (NFR4.2, NFR17.1, NFR17.2)

In the application layer, because each call needs its own reservation:

1. The circuit is told that the first call failed. If this opened it, there is no retry.
2. The settlement of the first reservation is sent, and the wait of 200 ms starts at the same time.
3. After both, a new pass and a new reservation are asked for. Without one of them the first failure stays the outcome.
4. The second call gets the time that is left. It is never followed by a third.

If the search is stopped during the wait, the first reservation is already settled and there is no second one. Each reservation is settled by the code that made it, once.

## Several sites (NFR4.1, NFR4.5, NFR4.6, NFR4.7)

| Situation | Behavior |
| --- | --- |
| One or two sites fail | `200 PARTIAL` with the others' offers |
| An unexpected error in one part | Caught at the edge of the part, logged with its cause, `ERROR` |
| Redis down | Reads fail within 200 ms and count as not stored; reservations fail, so Ignav and SerpApi are `ERROR` without a call; SkyRoute Air needs no Redis and answers |
| Redis back | It reconnects by itself, at most 2 s between attempts, as today |
| No site answers | `503`, with the summary header |

The circuit does not count failures of Redis, so all sites are asked again as soon as it is back.

## Gateway (NFR4.8)

The measurement can never change an answer: reading the header gives a value or unknown, and an error while recording is caught and logged once at `WARN`.

## Settings, start and stop

| ID | Design |
| --- | --- |
| NFR13.1 | The new stand-ins have a health check like Ignav's. `search-service` waits for the adapter and for the two stand-ins |
| NFR13.2 | The settings of each site, the circuit and the weights are checked as a whole at start; the first problem stops it and names the setting. Calls already used at or over the cut-off only give a warning |
| NFR13.3 | Health does not follow sites, circuits or Redis |
| NFR13.4 | As today: 14 s for running searches, then Compose waits up to 20 s. The executor of the parts closes after the web server, so running parts can settle |
| NFR13.5 | READMEs of `search-service`, `api-gateway`, Compose and `tests/load/` |

## Existing checks that change

With three sites, a `200` no longer proves that Ignav answered: SkyRoute Air answers also without Redis and without Ignav. A check that only looks at the status would pass for the wrong reason.

| Check | Today | With three sites |
| --- | --- | --- |
| `verify.sh`, search Bogota to Madrid | `200 COMPLETE`, two offers | The same, and the three sites are `OK` |
| `verify.sh`, after the Redis restart | Waits for a `200` | Waits for `COMPLETE`, so for Ignav and SerpApi too |
| `verify.sh`, Ignav's adapter stopped | `503` | `200 PARTIAL` with Ignav `ERROR`. Then the two stand-ins are stopped too, and the answer is `503` |
| `measure-search.sh`, 20 at once and the answers of 5 MB | Counts each `200` | Counts the answers with Ignav `OK` |
| Browser tests | 2, 20 and 40 cards | No change |

## Quality gates

| ID | Design |
| --- | --- |
| NFR12.1 | The JaCoCo limits of the services stay |
| NFR12.2 | Grouping, score, tags, status, circuit passes, retry and allowance have their failing test first. The circuit uses a clock that the test controls |
| NFR12.3 | The contract test helper covers the new fields of C1, the live check of C2 and every stand-in file |
| NFR12.4 | ArchUnit as today: only the adapters know Resilience4j, Redis and HTTP; the order of the steps, the retry and the parts are in the application layer without Spring |
| NFR12.5 | Grouping and ordering receive the results in the fixed order of the sites, not in the order of arrival, and every tie ends with the offer ID |

## Rollback

The pull requests are reverted from the newest to the oldest. The form of stored results and counters does not change. SerpApi and SkyRoute Air each have a switch in the settings; with both off, the service searches Ignav only.

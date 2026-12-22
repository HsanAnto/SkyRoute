# Reliability Design - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-requirements/reliability-requirements.md` and `tech-stack-decisions.md`, `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF1 to WF4) and `rules.md`, `inception/contract-design/contract-summary.md` (C1, C2), `nfr-design-questions.md`.

## Failures of Ignav

The adapter turns every end of a call into one value of a fixed list, in one place. The answer, the log line and the metric all come from it.

| Result | When | Search | Link |
| --- | --- | --- | --- |
| `SUCCESS` | `200` with something usable | `200` | `200` with a link |
| `EMPTY`, search | `200` with no itineraries; `404 route_not_found`; `424 unsupported_search` | `200`, no offers | - |
| `EMPTY`, link | `200` with no suitable link; `404 itinerary_not_found` | - | `200`, no link |
| `GONE` | `404 ignav_id_not_found`, link only | - | `410` |
| `UNREADABLE` | `200` that is malformed, cut off, too large or unfinished in time; for a search, also itineraries of which none is usable | `502`, charged | `502`, charged |
| `OWNER_NEEDED` | `401`, `402`, `403`, `429` | `502` | `502` |
| `REFUSED` | Any other status or code, `3xx` included, and the codes above when they answer the other operation | `502` | `502` |
| `TIMEOUT` | No status within the limit | `502` | `502` |
| `UNREACHABLE` | Connection refused or not made, name not found, TLS failure, connection lost before a status | `502` | `502` |

"Charged" means the `502` carries `realCall: true`, in real mode only. An error body is read up to 16 KB, only for its code; when it cannot be read, the status alone decides.

| ID | Design |
| --- | --- |
| NFR4.1 | The table above, with one test for each row and status |
| NFR4.2 | Mapping one itinerary gives an offer or a reason, never an exception that ends the loop. If the stream itself breaks, the whole answer is `UNREADABLE`, because the rest is lost |
| NFR4.3 | The `EMPTY` row |

## A press and its claim

```mermaid
flowchart TD
  P[Press] --> R{Stored search and link}
  R -->|link known| A1[200]
  R -->|search gone| A2[410]
  R -->|found, no link| C{Take the claim}
  C -->|taken by another| W[Look every 100 ms] --> A3[Its answer]
  C -->|taken| L[Place, reserve, call] --> F[Settle and finish the claim] --> A4[Own answer]
```

Text fallback: a press reads the stored search and link. A known link answers at once and a missing search answers `410`. Otherwise it tries to take the claim. If another press has it, it looks every 100 ms and gives that press's answer. If it takes it, it takes a call place, reserves, calls, then settles and finishes the claim, and answers.

| Claim state | Set when | A waiting press answers |
| --- | --- | --- |
| Removed, link stored | The adapter answered `200` with a result we can use | `200`, with or without the link |
| `PAUSED` | A limit was reached | `503 provider-paused` |
| `GONE` | The adapter answered `410` | `410` |
| `FAILED` | Any other failure of the call; a `200` that cannot be read or whose link fails our check; an unexpected error | `503 no-provider-available` |
| `NOT_STARTED` | No place free, or the reservation could not be made | The same `503` as the first press |
| Gone without a link | The holder stopped, storing failed, or the stored search ended or was replaced during the lookup | `503 no-provider-available` |

| ID | Design |
| --- | --- |
| NFR4.4 | Stored entries are read before any limit is checked and without the adapter |
| NFR4.5 | A failed press changes only its claim, which ends after 5 s. The page can offer the button again |
| NFR4.6 | The table above, one test for each row |
| NFR4.7 | A running claim expires after 6 s, which is longer than the longest press, 4.5 s. Both grow with the link time limit when it is changed. A call never settled stays counted |
| NFR4.8 | Each use of Redis fails within 200 ms, or at once while disconnected, and the press answers `503 service-unavailable`. A waiting press stops at its first failed read. Reconnection as in U2 |
| NFR4.9 | The finish script deletes the stored search on `410` when its `storingId` is the same |

Two rare cases are accepted (Infrastructure Design Q1). The second press answers `503` although the first one got the link when the stored search ended or was replaced during the lookup, or when the first press used almost its whole time. In the first case searching again solves it; in the second, pressing again gives the stored link with no call.

A waiting press uses a link only when its `storingId` is the one it read with the search.

If Redis fails after the call, the traveler still gets the link; the failure is logged and counted, and the claim ends by itself.

## Retries and circuit breaker

None in this Unit. In phase 2 (F2-3, U7) they are added in the two classes that already hold the time limits: the one that calls Ignav and the one that calls the adapter. U7 decides which of the two, and the retry must fit in the same limits and reserve its own call.

## Start, health and stop

| ID | Design |
| --- | --- |
| NFR13.1 | Every new setting has a default in Compose. A missing `.env` starts the stand-in |
| NFR13.2 | A failure analyzer prints the variable and what to do for each refusal, with no stack trace. The key's value is not in the exception |
| NFR13.3 | No health indicator for Ignav |
| NFR13.4 | The adapter gets the 5 s shutdown limit that `search-service` has; the gateway keeps its own setting. Compose waits 10 s |
| NFR13.5 | Sections in both READMEs, with the exact commands. The clear command does not change |
| NFR13.6 | New key prefix `search:v2:` |

## Quality gates

| ID | Design |
| --- | --- |
| NFR12.1 | JaCoCo rules as they are, for the three services |
| NFR12.2 | Existing checks, plus the ArchUnit rules of the security design. Only the outbound HTTP package of each service uses Resilience4j |
| NFR12.3 | The code plan puts the failing test first for: mode, mapping, limit of 200, link choice and check, press outcomes and settling |
| NFR12.4 | The adapter's tests validate each stub request and answer against a trimmed copy of Ignav's specification, kept in the test resources with its source and date. C1 and C2 are validated as today |

The stubs live in `infra/docker-compose/wiremock/ignav/` and the adapter's tests load them from there, so Compose and the tests cannot differ. The path pattern of `ci-provider-ignav.yml` gains that folder.

## Recovery

- **Real calls misbehave**: set `IGNAV_REAL_API=false`, recreate the adapter, clear the stored results.
- **Key refused or allowance used up**: searches and presses fail with one `ERROR` line each; stored ones keep working. Correct the account or go back to the stand-in.
- **Key leaked**: revoke it on Ignav's site, replace it in `.env`, recreate the adapter.
- **Change that goes wrong**: revert its squash commit and restart the stack. The older version ignores the `search:v2:`, link and claim entries, and the counters keep their format.

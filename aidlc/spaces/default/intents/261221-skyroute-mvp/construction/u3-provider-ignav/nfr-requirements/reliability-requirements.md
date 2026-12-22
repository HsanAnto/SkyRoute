# Reliability Requirements - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF1 to WF4) and `rules.md` (BR1.3, BR3.3 to BR3.7, BR4.3, BR4.4, BR5.2 to BR5.10), `inception/requirements-analysis/requirements.md` (NFR4, NFR12, NFR13), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-requirements-questions.md` Q1 and Q3.

There is no availability target: the stack runs on demand on a laptop. Every failure must be bounded in time, visible, and cost at most one call.

## Failure behavior

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR4.1 | Ignav down, slow, refusing the key, out of allowance or answering badly gives a `502` from the adapter within NFR1.1 or NFR1.4, and a `503` to the traveler within NFR1.3 or NFR1.6 | Integration tests with stubs: refused connection, no answer, `400`, `401`, `402`, `403`, `424`, `429`, `500`, `503`, malformed and cut-off bodies |
| NFR4.2 | One unusable itinerary never removes the others | Unit and integration tests, one for each reason of BR3.3 |
| NFR4.3 | An unknown route, or a search Ignav does not support yet, is an empty result and not a failure | Integration tests: empty `200`, `404 route_not_found`, `424 unsupported_search` |
| NFR4.4 | Stored searches, offer details and links already looked up keep answering while Ignav or the adapter is down, and when the quota is used up | Integration test |
| NFR4.5 | A failed press leaves the results usable, and after 5 s the traveler can press again | Integration test |
| NFR4.6 | A press that waits gets the answer of the press it waits for, in every case: link, no link, paused, gone, failed, not started (Q3). Two rare cases are accepted, where it answers `503` although the first press got a link: the stored search ended or was replaced during the lookup, or the first press used almost its whole time | One integration test for each case |
| NFR4.7 | If `search-service` stops during a lookup, the claim disappears within 6 s and the call stays counted | Integration test that leaves a claim with no holder |
| NFR4.8 | With Redis down, a press answers `503` within NFR1.6; the service recovers within 10 s of Redis coming back | Integration test with Redis stopped |
| NFR4.9 | An offer Ignav no longer knows discards its stored search, and searching again gives working offers | Integration test |

Retries and the circuit breaker arrive in phase 2 (F2-3).

## Start-up, health and shutdown

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR13.1 | Both services start with `docker compose up`, with no key and no new setting needed | Stack check |
| NFR13.2 | A refused start names the setting and how to correct it, never the key | Start-up tests |
| NFR13.3 | The adapter's health is `UP` while Ignav is down and does not call Ignav | Integration test |
| NFR13.4 | On shutdown each service finishes the running calls for up to 5 s, which covers NFR1.3 and NFR1.6 | Integration test |
| NFR13.5 | The adapter README covers the switch, the key, what each action costs, the real-key demo and how to go back. The README of `search-service` says that links share the counters, and its clear command also removes links and claims | Pull request review; steps run once on the local stack with the stand-in |
| NFR13.6 | Entries stored by the previous version are ignored after the update and disappear by themselves | Integration test with an old entry |

Stored searches, links and claims need no backup. Losing a link costs one more call.

## Quality gates

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR12.1 | At least 80% line coverage of the domain layer and 70% of each changed service | JaCoCo in CI |
| NFR12.2 | No blocking static-analysis issue; formatting clean; hexagonal rules hold | SonarCloud, Spotless and ArchUnit in CI |
| NFR12.3 | Mapping, link choice, start-up checks, one call per offer and quota settlement are written test-first; HTTP and Redis code is tested right after it is written | Code plan and review |
| NFR12.4 | Requests and answers are validated against C1 and C2 in `contracts/`, and the stubs against a copy of the parts of Ignav's published specification that we use | Contract tests |

## Real-key demo

Pending until the owner has a key. It is an owner task (WF5) of four or five counted calls, never part of an automated test. It is recorded as pending in the pull request and does not block the Unit.

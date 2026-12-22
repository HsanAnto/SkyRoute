# Functional Specification - u2-search-service

Unit U2 implements the service side of stories US2.1, US2.2, US2.3, US2.5, US2.6 and US2.7 of `inception/user-stories/stories.md`. Inputs: `inception/units-generation/unit-of-work.md`, `inception/units-generation/unit-of-work-story-map.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (SearchService), `inception/contract-design/contract-summary.md` (C1, C2, C7, C8), `functional-design-questions.md` Q1 to Q4. `entities.md` and `rules.md` are the source of truth for data and rules; this file owns the workflows and states.

## Purpose

Replace the phase 0 stub with the real search service: airport suggestions, validated searches against one provider, stored results, quota protection, prices in three currencies and offer details.

Not in this Unit: retries, the circuit breaker, several providers at once, grouping, tags, the comparison of providers in metrics and its dashboard (U7, phase 2); the real Ignav adapter (U3); the pages (U4).

## Participants

| Participant | Role |
| --- | --- |
| WebApp, through the gateway | Calls C1 |
| SearchService | Everything in this document |
| Provider adapter (IGNAV) | Answers C2 and says whether the call was real |
| The store | Holds stored results and usage counters |
| Reference data | Airport list bundled with the service; exchange-rate file (C7) |

## Workflows

### WF1. Suggest airports (US2.1)

1. A query arrives at `GET /airports`.
2. A missing or over-long query answers `400`; under 2 characters answers an empty list (BR1.3).
3. The service matches and orders the airports (BR1.1, BR1.2) and answers up to 10.

The store is not used, so suggestions work while it is down.

### WF2. Search (US2.2, US2.5, US2.6, US2.7)

1. A request arrives at `POST /searches`. The service checks every field (BR2.1 to BR2.6). Any error answers `400` and the flow ends.
2. It builds the search key for the active provider (BR4.2) and looks for a stored result.
3. **Found**: outcome `OK`, `fromCache` true (BR4.1). Go to step 8.
4. **Not found, or the read failed**: it reserves one call (BR5.1 to BR5.3).
   - At a limit: outcome `SKIPPED_QUOTA`. Go to step 8.
   - Store down: outcome `ERROR`, no call (BR5.6). Go to step 8.
5. It calls the adapter with the correlation ID and the requested currency as a hint, and waits up to 3 s (BR3.1, BR3.7).
6. It classifies the answer (BR3.2) and leaves out unusable offers (BR3.3).
7. It settles the reservation: kept for a successful real call, otherwise given back (BR5.4, BR5.5); a failed call also counts against the day's failed-call limit (BR5.7). At the same time, on `OK`, it stores the usable offers (BR4.3); a failed write is only logged (BR4.5).
8. It records the measurements of the outcome, whatever it is (BR3.8), and decides the status (BR3.4).
9. When no provider answered and not all were skipped, it answers `503` and the flow ends.
10. Otherwise it prices each offer in the requested currency (BR6.1 to BR6.3), gives it its offer ID and itinerary key, orders the list (BR3.5) and answers `200` with the provider entry (BR3.6).

**Time**: each use of the store is limited to 200 ms. The slowest path waits for it three times (read, reserve, then settle and store together) around a 3 s call. With 0.2 s for the service's own work that is 3.8 s, which stays inside the gateway's 4 s limit.

### WF3. Offer details (Q2)

1. A request arrives at `GET /offers/{offerId}` with currency and passengers. Invalid parameters answer `400` (BR2.5, BR2.6).
2. The service reads the offer ID; text that is not one answers `404` (BR7.3).
3. It reads the stored result named by the ID. Store down answers `503` (BR7.4).
4. Result gone, offer not in it, or other passengers: `410` (BR7.2).
5. Otherwise it prices the offer in the requested currency and answers `200` (BR7.1). The currency may differ from the search's.

No provider is called. SkyRoute Air offers are asked live through the C2 re-check operation when that provider arrives in phase 2.

### WF4. Start-up

1. The service loads the airport list, the exchange rates and the provider settings.
2. Anything missing or invalid stops it, naming the cause (BR1.4).
3. The store may be down at start-up: the service starts and WF2 step 4 applies until it is back. No restart is needed.

### WF5. Owner tasks, documented in the service README

- **Switch Ignav from simulated to real calls**: change the adapter setting, then clear the stored results, so that simulated offers are not shown as real for up to 30 minutes. The counters are kept.
- **Restore a lost lifetime counter**: set it to the usage shown on the provider's own account page before enabling real calls.
- **Raise a limit**: change the setting and restart.

## States

### Call reservation

```mermaid
stateDiagram-v2
  [*] --> Reserved: every limit has room
  [*] --> Refused: a limit is reached
  Reserved --> Kept: successful real call
  Reserved --> GivenBack: simulated, failed or timed out
  Reserved --> Kept: service stopped or giving back failed
  Refused --> [*]
  Kept --> [*]
  GivenBack --> [*]
```

Text fallback: a reservation starts as Reserved when every limit has room, or Refused when one is reached. Reserved becomes Kept after a successful real call, or when the service stops or giving back fails. Reserved becomes GivenBack when the call was simulated, failed or timed out.

### Stored result

```mermaid
stateDiagram-v2
  [*] --> Fresh: provider outcome OK
  Fresh --> Expired: 30 minutes pass
  Fresh --> Expired: owner clears stored results
  Expired --> Fresh: same search runs again
```

Text fallback: a result is Fresh when stored, becomes Expired after 30 minutes or when the owner clears it, and is Fresh again when the same search is run.

### Provider outcome to answer (one active provider)

| Outcome | Answer | Offers | Stored | Call counted |
| --- | --- | --- | --- | --- |
| `OK` from the store | `200 COMPLETE` | Stored offers | Already | No |
| `OK`, real call | `200 COMPLETE` | Usable offers, maybe none | Yes | Yes |
| `OK`, simulated call | `200 COMPLETE` | Usable offers, maybe none | Yes | No |
| `SKIPPED_QUOTA` | `200 PARTIAL` | None | No | No |
| `TIMEOUT` | `503` | - | No | No |
| `ERROR`, call failed | `503` | - | No | No |
| `ERROR`, real answer with no usable offer | `503` | - | No | Yes |
| `ERROR`, store down | `503` | - | No | No |

## Contract corrections

Made in `contracts/` before the code (project rule). No client reads these fields yet, so none of them breaks a consumer.

| Contract | Correction | Reason |
| --- | --- | --- |
| C1 Offer and `alsoAvailableAt` | `approximate` becomes `approximatePrice` | FR3.6, `docs/03`, `docs/04` |
| C1 ProviderStatus | `fromCache` is filled from phase 1 | AC2.7.1 |
| C1 `GET /airports` | `query` has no minimum length | FR2.1 |
| C1 `GET /offers/{offerId}` | Describes the stored result for real providers; adds `400` and `503 /problems/service-unavailable` | Q2, Q4 |
| C1 `POST /searches` | Adds `413 /problems/payload-too-large` for a body over 16 KB | NFR9.4 |
| C2 `GET /offers/{providerOfferId}` | Says it is used only for providers asked live | Q2 |
| C2 `ProviderOffer.price` | Says it is the total for all passengers, infants included, and all slices | AC2.3.1, design review |
| C2 `providerOfferId` | At most 256 printable ASCII characters | Keeps the offer ID within 512 characters, design review |
| C7 | Schema file and rate file created as agreed | `bolt-plan.md` B2 |

`docs/03` and `docs/04` are updated in the same pull request for the offer details and the reservation of calls.

## Derived views

### Entity relationships (from `entities.md`)

```mermaid
erDiagram
  SearchRequest ||--|| Passengers : has
  SearchRequest }o--|| Airport : origin
  SearchRequest }o--|| Airport : destination
  SearchKey ||--|| SearchRequest : identifies
  StoredResult ||--|| SearchKey : keyed_by
  StoredResult ||--o{ ProviderOffer : contains
  SearchResult ||--|{ ProviderOutcome : contains
  SearchResult ||--o{ Offer : contains
  Offer ||--|| OfferId : identified_by
  Offer ||--|| Money : price
  Offer ||--|{ Slice : contains
  ProviderOffer ||--|{ Slice : contains
  Slice ||--|{ Segment : contains
  ProviderProfile ||--o{ UsageCounter : limits
  Reservation }o--|{ UsageCounter : increases
```

Text fallback: a SearchRequest has Passengers and two Airports. A SearchKey identifies a request for one provider and keys a StoredResult, which contains ProviderOffers. A SearchResult contains ProviderOutcomes and Offers. An Offer has an OfferId, a Money price and Slices made of Segments. A ProviderProfile limits UsageCounters, which a Reservation increases.

### Rules summary (from `rules.md`)

- Airports: BR1.1 to BR1.4.
- Validation: BR2.1 to BR2.6.
- Provider and answer: BR3.1 to BR3.8.
- Stored results: BR4.1 to BR4.5.
- Quota: BR5.1 to BR5.7.
- Prices: BR6.1 to BR6.3.
- Offer details: BR7.1 to BR7.4.
- Operation: BR8.1, BR8.2.

## Edge cases settled

| Condition | Behavior |
| --- | --- |
| Same search twice at once, nothing stored | Both call the provider and both count if real; the later answer replaces the earlier one. The daily cap bounds the cost |
| Many simulated searches at once | Each holds a reservation while it runs, so more than 30 at the same moment can show `SKIPPED_QUOTA`. Load tests raise the daily cap by configuration |
| Limit reached, then the adapter is switched back to simulated calls | Still skipped, because the service cannot know the next call is simulated; the owner raises the limit or waits for the next period |
| Timed-out or failed call that the provider charged | Not counted in the quota, but counted in the day's failed-call limit: at 30 the provider is skipped until the next UTC day (BR5.7) |
| Adapter not running | The request never leaves (connection refused, address not found or no connection within its limit): `ERROR`, not counted anywhere, because nothing was charged |
| Reservation made before midnight UTC, settled after | The original day and month are corrected (BR5.5) |
| Provider returns no flights | `200 COMPLETE` with an empty list, stored; the page shows the no-flights text (AC2.3.4) |
| Provider answers in a currency with no rate | Those offers are left out; if none is left, `ERROR` |
| Stored entry unreadable or from an older version | Treated as not stored |
| Rates changed and service restarted | Stored offers use the new rates at once |
| Offer details after the result expired and the same search ran again | The same offer ID works again if the provider still returns that offer |
| Departure date already over at the origin but not yet at UTC-12 | Accepted; the provider may return nothing (Q1) |
| Unknown extra fields in the request | Ignored |
| Browser closes the request | The provider call finishes or times out, and the reservation is settled normally |

## Assumptions

- The store keeps the lifetime counter across restarts and never evicts it. The current local setup saves nothing to disk; NFR Requirements and Infrastructure Design of this Unit change that (ADR-002, ADR 0007).
- The return date has no upper limit of its own, because FR3.1 limits only the departure.

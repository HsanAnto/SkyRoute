# Functional Specification - u3-provider-ignav

Unit U3 implements the provider side of stories US2.4 and US2.6 of `inception/user-stories/stories.md`. Inputs: `inception/units-generation/unit-of-work.md`, `inception/units-generation/unit-of-work-story-map.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (IgnavAdapter, SearchService), `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q3, and Ignav's public specification. `entities.md` and `rules.md` are the source of truth for data and rules; this file owns the workflows and states.

## Purpose

Replace the phase 0 stub, whose Ignav shapes were guesses, with an adapter for the real Ignav API, and give travelers a booking link when they ask for one.

This Unit changes two services:
- `provider-ignav`: the real mapping, the safety switch and the link lookup.
- `search-service`: the link request, because the quota and the stored searches live there.

Not in this Unit: retries and the circuit breaker (U7, phase 2); the "Book on Ignav" button (U4); baggage, operating carriers and Ignav's airport, flexible and cheapest-date searches (not used).

## Participants

| Participant | Role |
| --- | --- |
| WebApp, through the gateway | Calls C1; the button arrives in U4 |
| SearchService | Stored searches, stored links, quota |
| IgnavAdapter | Translates C2 to Ignav and back |
| Ignav, or its stand-in | Fares and booking links |
| The store | Stored searches, links, claims and usage counters |

## Workflows

### WF1. Search Ignav (US2.6; the search itself is US2.2 in U2)

1. `search-service` reserves a call and sends the C2 search with the correlation ID (BR1.6, U2 WF2).
2. The adapter checks the request (BR2.1). An error answers `400` with no call.
3. It chooses one-way or round trip, the country, the passengers, the cabin and the agency setting (BR2.2 to BR2.5).
4. It makes one call to the address its switch selects (BR1.2, BR1.4).
5. Nothing to sell answers `200` with no offers (BR3.5). A failure answers `502` (BR3.6, BR3.7).
6. It turns each itinerary into an offer (BR3.1, BR3.2, BR3.4) and leaves out unusable ones (BR3.3) and any beyond 200 (BR3.8). When itineraries came and none is usable, it answers `502` (BR3.7).
7. It answers the offers in Ignav's order with `realCall` (BR1.2). `search-service` settles the reservation and stores the offers with their tokens (U2 BR5.4, U2 BR4.3).

### WF2. Ask for a booking link (US2.4)

1. The traveler presses "Book on Ignav". The page sends `POST /api/v1/offers/{offerId}/booking-link`. It is a POST so that nothing that only follows links can spend a call.
2. `search-service` reads the offer ID, the stored search and any stored link in one use of the store. Unknown ID, gone search and unreachable store end here (BR5.7).
3. A link already known answers `200` with no call (BR5.2).
4. It takes the claim for this offer, checking again for a stored link in the same step. If another press holds the claim, this one waits for and gives that press's answer (BR5.3).
5. It reserves one call. At a limit it answers `503 /problems/provider-paused` (BR5.4).
6. It sends the token and the number of directions to the adapter: C2 `POST /offers/booking-link`.
7. The adapter makes one call to Ignav and chooses the link (BR4.1, BR4.2), or answers that there is none (BR4.3), that the offer is gone (BR4.4), or a failure (BR3.6, BR3.7).
8. `search-service` settles the reservation (BR5.5), stores a `200` result (BR5.6) or discards a forgotten search (BR5.10), and ends its claim (BR5.3). These start together, so they take the time of one use of the store.
9. It answers `200` with the link, `200` with `available: false`, `410` or `503` (BR5.7).

**Time**: the store is used up to four times (read, claim, reserve, settle), each limited to 200 ms. With 0.2 s for the service's own work and a lookup budget of 3.5 s, a press ends within 4.5 s, inside the gateway's 5 s (BR5.8). A waiting press looks at the claim every 100 ms and calls nobody. A search ends within 4.8 s: its budget grows from 3 s to 4 s in this Unit.

### WF3. Adapter start-up

1. Read the switch, the addresses, the key and the agency setting.
2. Stop on any unsafe or incomplete combination, naming the setting (BR1.3).
3. Log one line saying whether real calls are on or off. The key is not logged and Ignav is not called (BR1.4, BR1.5).

### WF4. Turn real calls on, an owner task (documented in the READMEs)

1. Put the key in `infra/docker-compose/.env` as `IGNAV_API_KEY`. The file is ignored by Git and is never committed.
2. Set the lifetime counter to the usage shown on Ignav's own account page (U2 WF5).
3. Set `IGNAV_REAL_API=true` in the same file and recreate the adapter with `docker compose --profile apps up -d provider-ignav`; a plain restart does not read the file again.
4. Clear the stored results, links and claims with the one documented command, so that stand-in offers are not shown as real and their tokens are not sent to Ignav.
5. To go back, set it to `false`, recreate the adapter and clear again.

Today Compose gives the adapter a fixed `IGNAV_REAL_API: "false"` and no key. This Unit makes it pass both from `.env`, with `false` and no key when they are absent.

### WF5. Real-key demo, pending until the key exists

Four real calls, or five if the first offer has no link, confirm what Ignav does not document. Each goes through `search-service`, so each is reserved and counted.

| Call | Confirms |
| --- | --- |
| BOG to MAD, one way, 1 adult, USD | Mapping, latency, token length, number of itineraries, size of the stored result |
| The same with 2 adults | Whether the price is the total for all passengers |
| BOG to MAD, round trip, 1 adult, COP | Inbound leg, country and currency |
| Booking link of one offer | Link shape and latency |

If the price turns out to be per person, BR3.2 changes to multiply it before any real price is shown to anyone but the owner.

## States

### Call mode at start-up

```mermaid
stateDiagram-v2
  [*] --> Checking
  Checking --> StandIn: switch off and stand-in address is safe
  Checking --> Real: switch on and key present
  Checking --> Stopped: any other combination
  StandIn --> [*]
  Real --> [*]
  Stopped --> [*]
```

Text fallback: at start-up the adapter checks its settings. It runs on the stand-in when the switch is off and the stand-in address is safe, runs on the real Ignav when the switch is on and a key is present, and stops in any other case. The mode cannot change while it runs.

### Link of one offer, while its search is stored

```mermaid
stateDiagram-v2
  [*] --> NotAsked
  NotAsked --> LookingUp: press wins the claim and a call is reserved
  NotAsked --> NotAsked: paused by quota
  LookingUp --> Known: link found
  LookingUp --> NoLink: Ignav has no suitable link
  LookingUp --> NotAsked: failed, timed out or not started, after 5 s
  LookingUp --> Gone: Ignav no longer knows the offer
  Gone --> [*]: stored search discarded
  Known --> [*]: search expires
  NoLink --> [*]: search expires
  NotAsked --> [*]: search expires
```

Text fallback: a link starts as NotAsked. A press that wins the claim and reserves a call moves it to LookingUp; a quota limit leaves it NotAsked. A lookup ends as Known with a link, NoLink without one, back to NotAsked 5 seconds after a failure, or Gone when Ignav no longer knows the offer, which discards the stored search. Known and NoLink answer later presses with no call. Everything ends when the stored search expires.

### Ignav answer to adapter answer and quota (real calls on)

| Ignav | Search answers | Link lookup answers | Reservation |
| --- | --- | --- | --- |
| `200`, usable | `200` with offers | `200` with a link | Kept |
| `200`, nothing in it | `200`, no offers | `200`, no link | Kept |
| `200`, but too large, cut off, too slow to finish or unreadable, or with nothing usable | `502` with `realCall: true` | `502` with `realCall: true` if unreadable; no suitable link is `200`, no link | Kept |
| `404 route_not_found`, `424 unsupported_search` | `200`, no offers | - | Kept |
| `404 itinerary_not_found` | - | `200`, no link | Kept |
| `404 ignav_id_not_found` | - | `410` | Given back, counted as failed |
| `400`, `401`, `402`, `403`, `429`, other `404` and `424`, `5xx`, redirect | `502` | `502` | Given back, counted as failed |
| No answer in time | `502`, or the caller stops waiting first | Same | Given back, counted as failed |
| Connection to Ignav refused | `502` | `502` | Given back, counted as failed, because `search-service` cannot tell it from other failures |

Ignav says it does not charge error answers. The rows that keep the reservation for a `404` or `424` count one call too many on purpose: the service may stop early, never late.

### Ignav fields used

| Ours | Ignav search answer |
| --- | --- |
| `bookingToken` | `itineraries[].ignav_id` |
| `price` | `price.amount`, `price.currency`; `price.status` only for the log |
| First and second slice | `outbound`, `inbound` |
| Slice `durationMinutes` | `duration_minutes` of the leg; when absent, from `departure_time_utc` of its first segment to `arrival_time_utc` of its last |
| Segment `carrier`, `carrierName`, `flightNumber` | `marketing_carrier_code`, `marketing_carrier_name`, `flight_number` |
| Segment `origin`, `destination` | `departure_airport`, `arrival_airport` |
| Segment `departure`, `arrival` | `departure_time_local`, `arrival_time_local` |
| Segment `aircraft` | `aircraft` |

| Ours | Ignav request |
| --- | --- |
| Search | `origin`, `destination`, `departure_date`, `return_date`, `adults`, `children`, `infants_on_lap`, `cabin_class`, `market`, `allow_third_party` |
| Link lookup | `ignav_id`, `allow_third_party` |

| LinkCandidate | Ignav link answer |
| --- | --- |
| `legs` | `booking_options[].legs` |
| `sellerType`, `precision`, `price`, `address` | `links[].provider_type`, `specificity`, `price`, `url` |
| Currency for comparing prices | `itinerary.price.currency` |

## Contract changes

Made in `contracts/` before the code (project rule). All are additions, so no consumer breaks.

| Contract | Change | Reason |
| --- | --- | --- |
| C2 `ProviderOffer` | Optional `bookingToken`, 1 to 2048 printable ASCII characters | BR3.4 |
| C2 `POST /offers/booking-link` | New. Request: `bookingToken`, `slices` (1 or 2). Answers `200` with `provider`, `realCall`, `available` and `bookingLink`; `400`; `410`; `502` | WF2 |
| C2 `502` problem | Optional `realCall: true` | BR3.7 |
| C1 `Offer` | Optional `bookingLinkOnRequest: true`; `bookingLink` absent means "Link unavailable" only when this is absent too | BR5.1 |
| C1 `POST /offers/{offerId}/booking-link` | New. No body. Answers `200` with `available` and `bookingLink`; `404`; `410`; `413`; `503` | WF2 |
| C1 and `docs/04` problems | New `/problems/provider-paused`, `503` | BR5.4 |

The token travels in a request body, not in an address, so it stays out of access logs. The C2 operation is not specific to Ignav; U5 decides whether SerpApi uses it.

## Corrections to approved documents

Decided in Q1 and made in this Unit's pull request, because the original text assumed a free link in the search answer.

| Document | Correction |
| --- | --- |
| Requirements FR3.2 | The time limit for each provider is 4 seconds instead of 3 |
| Stories D1, AC3.1.3, AC3.2.2; `mockups.md`; `unit-of-work.md` (U7); `bolt-plan.md` | The same new limits: 4 s for each provider, inside the gateway's 5 s |
| Requirements FR4.6 | "Book on..." uses the link returned with the search when there is one; otherwise it is asked for once, when pressed, under the provider's quota |
| `contract-summary.md` (C1) | It says `POST /offers/{id}/booking-link` was removed from the MVP; it is back, as in WF2 |
| `contract-summary.md` (C2, C8) and `components.md` (SearchService) | The search budget is 4 s and the gateway's limit for `search-service` is 5 s, instead of 3 s and 4 s |
| `components.md` (IgnavAdapter) | Offers come with a booking token, and the link is a separate operation |
| Stories AC2.4.1 | The link opens after it was asked for; the new tab and its accessible name stay as they are |
| Stories AC2.4.2 | A link already looked up is opened with no provider call while its search is stored. A lookup makes one call, reserved against the provider's limits; after a failure, pressing again may make another |
| Stories AC2.4.3 | The button is disabled with "Link unavailable" when results show if the offer has no link and none can be asked for, or after a press that found none |
| Requirements FR7.1 | No change: the link still opens in a new tab |
| Requirements A7 | Offer details still make no call; asking for a booking link may |
| `docs/02`, `docs/03`, `docs/04`, `docs/05` | The new time limits, how Ignav links work, the new operation, the counters shared by searches and links, `IGNAV_REAL_API` as the only switch |
| ADR 0007 | A short addition: link lookups reserve and settle like searches |

## Notes for U4

- Browsers may block a tab opened after waiting for an answer. The page should open the tab in the press itself and send it to the link when it arrives.
- `available: false` shows "Link unavailable" (AC2.4.3); `provider-paused` needs its own text.
- Ignav's page shows the current price, which can differ from the one in the results.

## Derived views

### Entity relationships (from `entities.md`)

```mermaid
erDiagram
  CallMode ||--o{ ProviderSearchRequest : answers
  ProviderSearchRequest ||--o{ ProviderOffer : returns
  ProviderOffer ||--|| Money : price
  ProviderOffer ||--|{ Slice : contains
  Slice ||--|{ Segment : contains
  StoredResult ||--o{ ProviderOffer : contains
  StoredResult ||--o{ StoredLink : has
  StoredLink |o--|| ProviderOffer : for
  LookupClaim |o--|| ProviderOffer : for
  LinkCandidate }o--|| BookingLinkResult : chosen_for
  BookingLinkResult ||--o| StoredLink : kept_as
```

Text fallback: the CallMode governs every ProviderSearchRequest, which returns ProviderOffers. An offer has a Money price and Slices made of Segments. A StoredResult contains ProviderOffers and has StoredLinks, at most one per offer. A LookupClaim exists for at most one lookup per offer. LinkCandidates are reduced to one BookingLinkResult, which may be kept as a StoredLink.

### Rules summary (from `rules.md`)

- Real calls and safety: BR1.1 to BR1.6.
- Asking Ignav: BR2.1 to BR2.5.
- Reading the answer: BR3.1 to BR3.8.
- Choosing the link: BR4.1 to BR4.5.
- The press in `search-service`: BR5.1 to BR5.10.
- Operation: BR6.1, BR6.2.

## Edge cases settled

| Condition | Behavior |
| --- | --- |
| Someone points the stand-in address at Ignav | The adapter does not start (BR1.3) |
| The stand-in redirects to another site | Not followed; provider error (BR1.4, BR3.6) |
| Key present, real calls off | Key ignored, never sent (BR1.5) |
| Real calls turned on without clearing stored results | Old offers show until they expire; pressing one sends a stand-in token, Ignav does not know it, the answer is `410` and the stored search is discarded. Only presses already running on its other offers can fail as well |
| The search could not be stored | Its offers show no link on request (BR5.1) |
| More than 200 itineraries | The 200 cheapest are kept (BR3.8). At their largest they take about 0.95 MB of the 1 MB limit |
| More than 3 stops in one direction | The itinerary is left out and logged (BR3.3) |
| First press cannot start its call (store down for the reservation, or 50 calls already running) | It answers `503`, and a press waiting for it gets the same `503` (BR5.3) |
| Pressing again right after a failure | The same answer for 5 s with no call, then a new lookup (BR5.3) |
| Ignav answers EUR or COP searches in another currency | The stated currency is kept and `search-service` converts it (BR2.3) |
| A currency we have no rate for | `search-service` leaves the offer out (U2 BR3.3) |
| Same flights returned twice at different prices | The cheaper is kept (BR3.4) |
| Flight number `0101`, or already `AV0101` | Digits are kept as received; the carrier code appears once (BR3.1) |
| Arrival reads earlier than departure across time zones | Accepted; the duration comes from Ignav or UTC times (BR3.3) |
| Round trip sold only as two purchases | "Link unavailable" (BR4.1, BR4.3) |
| Link with no scheme, as in Ignav's examples | Read as a secure address (BR4.2) |
| Traveler closes the page during a lookup | The lookup ends normally, is settled and stored |
| `search-service` stops during a lookup | The call stays counted; the claim disappears by itself |
| Same search stored again after expiring | New tokens and a new storing; earlier links do not apply (BR5.2) |
| A lookup ends after its search was stored again or cleared | Its link belongs to the old storing and is ignored |
| Quota used up, link already looked up | The link is still answered (BR5.2) |

## Assumptions

Ignav's documentation does not say these. Tests on the stand-in cannot prove them; WF5 does, except the last one.

- The amount is the total for all passengers. Ignav's own text for its other searches ("whole-trip fare for the party") points that way.
- A token stays valid for at least the 30 minutes a search is stored. If not, the press answers `410`, the stored search is discarded and searching again gets new offers (BR5.10).
- Ignav answers searches within 3.7 s and lookups within 3.2 s. The demo checks it.
- A call we stopped waiting for may have been charged. It is counted as failed, and at most 30 of them are possible in a day (U2 BR5.7).

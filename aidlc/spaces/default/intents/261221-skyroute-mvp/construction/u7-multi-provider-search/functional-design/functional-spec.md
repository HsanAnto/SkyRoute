# Functional Specification - u7-multi-provider-search

Unit U7 implements the service side of stories US2.7, US3.1 to US3.5 and US3.11 of `inception/user-stories/stories.md`, and the data that U8 needs for US3.8 and US3.9. It also builds two backlog items of `docs/07-backlog.md`: F2-10 (calls already used) and F2-11 (whole search time at the gateway). Inputs: `inception/units-generation/unit-of-work.md`, `inception/units-generation/unit-of-work-story-map.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q8. `entities.md` and `rules.md` are the source of truth for data and rules; this file owns the workflows and states.

## Purpose

Turn the search of one provider into a comparison of three: ask them at the same time, survive the failure of any of them, show each flight once with the price of every site, and prove the speed targets under load.

Not in this Unit: the adapters of SkyRoute Air (U6) and SerpApi (U5); the results page (U8); results that arrive site by site (F4-6, phase 4).

## Participants

| Participant | Role |
| --- | --- |
| WebApp | Calls C1 through the gateway |
| ApiGateway | Passes searches on and measures them (WF5) |
| SearchService | Everything else in this document |
| Ignav adapter | Answers C2 from its own stand-in; real calls stay off |
| Stand-ins for SerpApi and SkyRoute Air | Answer C2 in place of the adapters until U5 and U6 |
| The store | Stored results, booking links and usage counters |

## Workflows

### WF1. Search several providers (US3.1, US3.2, US2.7)

1. A request arrives at `POST /searches` and is validated as in U2. An error answers `400` and the flow ends.
2. The service starts WF2 for every active provider at the same time (BR1.1).
3. It waits until every part has ended. Each part ends within its own limit, so nothing else stops the wait (BR1.2, BR1.3).
4. It decides the status (BR3.1). When no provider is `OK` and not all were skipped for quota, it answers `503` with the search summary (step 8) and the flow ends.
5. It prices every usable offer in the requested currency (U2 BR6.1 to BR6.3).
6. It groups the offers of the same flights, chooses the card and lists the other sites (BR4.1 to BR4.3).
7. It scores, orders and tags the results (BR5.1 to BR5.5) and adds one entry for each provider (BR3.2).
8. It adds the header with the search summary (BR7.2) and answers `200`.

### WF2. The part of one provider

1. **Stored result**: when the provider can be stored and an equal search is stored, the outcome is `OK` from cache. The part ends. This comes first, so it also answers with an open circuit or a used-up allowance.
2. **Circuit**: when it is open, or another search is trying the provider, the outcome is `CIRCUIT_OPEN`. The part ends (BR2.2).
3. **Place**: when 50 calls to this provider are already running, the outcome is `ERROR`. The part ends.
4. **Reservation**: a provider with a limit needs one. At a limit the outcome is `SKIPPED_QUOTA`; without the store it is `ERROR`. The part ends. When this search was the trial of the circuit, the next search may try instead (BR2.3).
5. **Call**: the budget starts. The service calls the adapter with the correlation ID.
6. **Retry**: after a fast failure it settles the first reservation, waits 200 ms, reserves again and calls once more with the time that is left (BR1.4, BR1.5).
7. It classifies the answer and leaves out unusable offers (U2 BR3.2, BR3.3). The circuit is told how each call ended as soon as it ends, so before the retry of step 6 is decided (BR2.4).
8. It settles the open reservation by what the call was (BR1.5) and, on `OK`, stores the result, both at the same time.
9. It records the measurements of the outcome (BR7.1).

**Time.** The slowest part is Ignav's: read 0.2 s, reserve 0.2 s, budget 12.3 s, settle and store 0.2 s. With 0.2 s for the service's own work the search ends within 13.1 s, inside the gateway's 13.5 s. The settlement and the reservation of a retry happen inside the budget, so a retry never makes a search longer.

**Why a retry needs a fast failure.** The Ignav adapter also answers `502` when Ignav did not answer within 12 s. Without the 2 s window, that would start a second call with 0.3 s left, which would use the allowance for nothing.

### WF3. Offer details (US3.1)

1. An ID of a provider that can be stored is answered from the stored search, as in U2, now for each such provider.
2. An ID of SkyRoute Air is asked live through the re-check operation of C2 (BR8.1).
3. The answer is priced in the requested currency, or the failure has its own answer (BR8.2).

A booking link (`POST /offers/{offerId}/booking-link`) works as in U3 for any offer that says its link can be asked for. The ID of another site of a card (BR4.3) works like the ID of a card. Lookups are not retried, and the circuit neither counts nor stops them.

### WF4. Calls already used (F2-10)

1. At start-up the service reads the setting for Ignav, `IGNAV_CALLS_ALREADY_USED`, 0 by default. A wrong value stops the start (BR6.2).
2. Every check and every measurement of the lifetime limit uses the counter plus the setting (BR6.1).
3. The owner sets it to the figure on Ignav's own page minus the counter: today 9 minus 7, so 2. After a loss of the store the counter is 0, so it is Ignav's own figure.

This replaces the README step that writes the lifetime counter by hand. Doing both would count the same calls twice, so the README keeps only the setting.

### WF5. Measure a search at the gateway (F2-11)

1. The gateway notes the time when `POST /searches` arrives and passes the request on. It never reads the body.
2. When the answer comes, it reads the header with the search summary and removes it (BR7.3).
3. When the answer has been sent, it records the time by trip type and source. Without a readable header both are unknown (BR7.4). A `4xx` is not recorded.

The dashboard shows live and stored searches apart, one way and round trip apart, with the targets as lines, next to Ignav's own time. Because a search that skipped Ignav is fast, the count of each provider status is on the same dashboard.

### WF6. Load test (NFR1, NFR2)

1. The test stops when real calls are on for any provider, when it cannot tell, or when the limits leave no room for 20 calls at once (BR9.5).
2. It warms the services up with searches that do not count.
3. **Targets, all working**: 10 travelers at once, one way and then round trip. Every search is new and is checked (BR9.1, BR9.2).
4. **Stored**: the same few searches run again and again, and SkyRoute Air must answer live in every one (BR9.2).
5. **Targets, SkyRoute Air failing**: step 3 again. Then SkyRoute Air works again, and uncounted searches are made until its circuit has closed.
6. **Rare failure**: 70 rounds of 20 new searches at once (BR9.3).
7. It reports each target with its measured value, and the gateway's own measurement beside it for comparison.

**What it proves and what it does not.** The simulated times are fixed at what the real Ignav took in a few calls. The test therefore proves that SkyRoute adds little time under load and that one failing site does not slow a search. It cannot prove how often the real Ignav is slower than that. Only real searches can, and the dashboard of WF5 collects them.

**The failure of U2.** 14 of 20 searches failed once in 23 rounds because the adapter reached its limit of 2 s. The limit is now 12 s, so the same delay would only show as a slow search. That is why a round also fails when Ignav's part takes over 1 s more than simulated. If the failure still came once in 23 rounds, 70 rounds would show it with a probability of 95%; no failure in 70 rounds does not prove that it is impossible.

## States

### Circuit of one provider

```mermaid
stateDiagram-v2
  [*] --> CLOSED
  CLOSED --> OPEN: 5 or more of the last 10 calls failed
  OPEN --> TRIAL: 30 s passed and a search arrives
  TRIAL --> CLOSED: the trial call succeeds
  TRIAL --> OPEN: the trial call fails
  TRIAL --> TRIAL: the trial ended in any other way, the next search tries
```

Text fallback: a circuit starts CLOSED. It becomes OPEN when 5 or more of the last 10 counted calls failed. After 30 s the next search makes it TRIAL. A trial call that succeeds closes it, and one that fails opens it for another 30 s. A trial that ends in any other way (a `4xx`, no call made, an unexpected error, a cancelled search) leaves the trial to the next search. Calls that started before the circuit opened change nothing when they end. A restart of the service closes every circuit.

### Calls of one provider in one search

```mermaid
stateDiagram-v2
  [*] --> FirstCall: reserved or no limit
  FirstCall --> Ended: answer, timeout, slow failure or 4xx
  FirstCall --> Retry: fast failure, circuit closed, second reservation made
  FirstCall --> Ended: fast failure, but a limit is reached or the store is down
  Retry --> Ended: answer, timeout or any failure
  Ended --> [*]
```

Text fallback: the first call ends the part when it answers, times out, fails slowly or gets a `4xx`. A fast failure leads to one retry when the circuit is still closed and a second reservation could be made; otherwise the part ends with the first failure. The retry always ends the part.

### Provider outcomes to answer

| Outcomes of the three providers | Answer |
| --- | --- |
| All `OK`, with or without offers | `200 COMPLETE` |
| At least one `OK`, any other not | `200 PARTIAL` with the offers of those that answered |
| All `SKIPPED_QUOTA` (only possible without SkyRoute Air, which has no limit) | `200 PARTIAL`, no offers |
| None `OK`, at least one `TIMEOUT`, `ERROR` or `CIRCUIT_OPEN` | `503 /problems/no-provider-available` |
| The store is down, SkyRoute Air answers | `200 PARTIAL`, SkyRoute Air only |

## Contract changes

Written in `contracts/` before the code (project rule). All are additions or corrected descriptions, so no consumer breaks.

| Contract | Change | Reason |
| --- | --- | --- |
| C1 `alsoAvailableAt` | New `offerId` (always sent) and `bookingLinkOnRequest`; at most one entry for each other provider | BR4.3, AC3.3.2: without them the "Book on..." button of the other sites cannot work, because Ignav gives its links on request |
| C1 `tags` and `offers` | Described as filled: three tags, best first | BR5.1 to BR5.5 |
| C1 `POST /searches`, `503` | Says that open circuits count as sites that did not answer | BR3.1 |
| C1 `GET /offers/{offerId}` | `503 /problems/no-provider-available` for a live check that failed | BR8.2 |
| C2 `POST /offers/search` | Budget of 4 s for SERPAPI and SKYROUTE_AIR; the caller may repeat a failed call once | BR1.2, BR1.4 |
| C2 `GET /offers/{providerOfferId}` | Adds `400` and `502`, and the budget of 4 s. The offer IDs of SKYROUTE_AIR have only letters, digits, `-` and `_` | BR8.1, BR8.2 |
| C1 and C2 `Segment` | `carrier` is the two-character IATA code in capitals; `flightNumber` is that code followed by the number, no space (`IB6588`). The Ignav adapter already writes the code first; the rare carrier codes of 1 or 3 characters that it accepts are shown but not grouped | BR4.1 |
| C8 headers | New internal response header `X-Search-Summary` from `search-service` to the gateway, never sent to the browser; its four values are in BR7.2 | BR7.2, BR7.3 |

Documents to correct in the same pull requests:

- `docs/03`: grouping uses the carrier and flight number the ticket is sold under, not the operating carrier (see Assumptions); without Redis only providers with a limit are not called.
- `docs/04`: the search example with four providers, the new fields and the new header; flight numbers in the form of C2 (`IB6588`, not `6588`).
- `docs/05`: the search flow with retry, circuit and the store down; the note that phase 1 calls only Ignav.
- `docs/06`: the load test, with a stand-in for SkyRoute Air until U6.
- `docs/07`: F2-3, F2-4, F2-5, F2-10 and F2-11 as they are finished.

## Delivery in pull requests

One concern for each (team practices), in this order. The last one needs the others.

1. F2-10, calls already used (WF4). It depends on nothing else in this Unit.
2. The search of several providers: WF1 to WF3, with the stand-ins.
3. F2-11, the whole search time at the gateway (WF5), with the header in both services.
4. The load test (WF6).

## Derived views

### Entity relationships (from `entities.md`)

```mermaid
erDiagram
  ProviderProfile ||--|| ProviderCircuit : guarded_by
  ProviderProfile ||--o{ ProviderCall : receives
  ProviderCall ||--o| Reservation : covered_by
  SearchResult ||--|{ ProviderOutcome : contains
  SearchResult ||--o{ Offer : contains
  SearchResult ||--o| SearchTags : contains
  Offer ||--o{ OtherSite : lists
  BestWeights ||--o{ Offer : scores
  SearchSummary ||--|| SearchResult : describes
  SearchSummary |o--|| SearchTime : classifies
```

Text fallback: a ProviderProfile is guarded by one ProviderCircuit and receives ProviderCalls, each covered by a Reservation when the provider has a limit. A SearchResult contains ProviderOutcomes, Offers and SearchTags. An Offer lists OtherSites and is scored with the BestWeights. A SearchSummary describes the result and classifies the SearchTime that the gateway records.

### Rules summary (from `rules.md`)

- Asking the providers: BR1.1 to BR1.7.
- Circuit breaker: BR2.1 to BR2.4.
- Answer: BR3.1 to BR3.3.
- Same flight at several sites: BR4.1 to BR4.3.
- Tags and order: BR5.1 to BR5.5.
- Calls already used: BR6.1, BR6.2.
- Measurements: BR7.1 to BR7.4.
- Details of a live offer: BR8.1, BR8.2.
- Load test: BR9.1 to BR9.5.
- Operation: BR10.1, BR10.2.

## Edge cases settled

| Condition | Behavior |
| --- | --- |
| A provider answers just after its limit | Its answer is dropped and the outcome is `TIMEOUT`; the call stays counted, because it may have been real |
| The first call failed and the retry worked | Outcome `OK`; both calls count for the allowance if they were real, and both count for the circuit |
| The circuit opens because of the first call | No retry; the outcome is `ERROR`, and the next search gets `CIRCUIT_OPEN` |
| Several searches arrive when the 30 s have passed | One makes the trial; the others get `CIRCUIT_OPEN` |
| A provider answers `4xx` to one search | `ERROR` for that search only; not retried and not counted by the circuit, because the provider works |
| An offer has a flight number in an unusual form | It is shown as its own card, not grouped, and counted (BR4.1) |
| The connection is lost before the whole answer arrived | A failure for the circuit; retried when it was fast; the call stays counted, because it was sent |
| The same provider returns the same flight twice | The cheaper one is used; the other is left out and counted |
| Two sites with the same price | The exact price goes before the converted one, then the offer ID decides |
| One offer is the cheapest, the fastest and the best | It has the three tags |
| A very expensive offer joins the answer | The scores of the others do not change, because each is compared with the best value and not with the worst |
| Ignav stored, SerpApi not | The search counts as live at the gateway |
| Ignav skipped for quota, SerpApi stored | Live too: not every provider that can be stored was |
| The browser leaves before the answer | The provider calls end and are settled normally; the gateway records the search as unknown and not answered, apart from the targets (BR7.4) |
| Ignav's adapter answers `502` quickly after a real call | Retried once, and both calls count (Q5) |
| The calls already used are over the cut-off | The service starts, warns and skips Ignav |
| Two copies of the service | Each has its own circuits. The MVP runs one |
| Booking links while the circuit is open | Still looked up: they are other calls, asked for by a person |

## Assumptions

- **Flight identity.** FR5.1 names the operating carrier. Ignav's adapter and C2 carry the carrier and number the ticket is sold under (U3 BR3.1), and a flight number only has meaning together with that carrier. Grouping uses those. A flight sold under two numbers therefore shows as two cards.
- **Retry window of 2 s.** Not asked; D1 only says "fast". With the wait of 200 ms it leaves at least 10.1 s for the retry with Ignav and 1.8 s with the others, so a retry of SerpApi that starts at the last moment may run out of time. Accepted: the search does not get longer. It is a setting.
- **Stand-ins beside the real page.** Until U8, the page of phase 1 shows the cards of all sites and ignores the other sites, the tags and unknown provider names. This is accepted for the local stack.
- The stand-in of SkyRoute Air answers in about 100 ms, so that the target of 300 ms for stored searches measures SkyRoute and not the stand-in. U6 measures the real one.

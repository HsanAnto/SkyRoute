# Functional Design - u2-search-service - Questions

Inputs read: `inception/units-generation/unit-of-work.md` (U2), `unit-of-work-story-map.md` (US2.1, US2.2, US2.3, US2.5, US2.6, US2.7), `inception/user-stories/stories.md` (AC2.1.1 to AC2.7.4, defaults D1 to D8), `inception/requirements-analysis/requirements.md` (FR2 to FR4, FR5.4, FR16, assumptions A1 and A7), `inception/domain-design/components.md` (SearchService) and `decisions.md` (ADR-002, ADR-005), `inception/contract-design/contract-summary.md` (C1, C2, C7), `inception/delivery-planning/bolt-plan.md` (B2), `docs/03` to `docs/05`, `docs/07`, and the phase 0 stub in `services/search-service/`.

Already settled and not asked again:
- One provider (Ignav) with a 3 s budget. Retries, the circuit breaker and the parallel fan-out arrive in phase 2 with F2-3 (`docs/07`, project correction).
- The cache is read before the quota is checked, so a cached search still answers when the quota is used up (`docs/05`). The cache lasts 30 minutes and its key includes the currency (D7).
- Quota limits: 90% of the lifetime total (Ignav, default 1,000), 90% of the monthly limit (default 250), a daily cap (default 30), all in UTC and all configuration (FR4.2 to FR4.4).
- Airports come from a snapshot of the OurAirports open dataset (`bolt-plan.md`, B2).

Where the documents disagree, this design follows the requirements and `docs/`:
- An airport query under 2 characters answers an empty list (FR2.1, `docs/04`), not the `400` implied by `minLength: 2` in C1.
- The converted-price flag is named `approximatePrice` (FR3.6, `docs/03`, `docs/04`), not `approximate` as in C1.
- `fromCache` is filled from phase 1 (AC2.7.1, `bolt-plan.md` B2 demo), although C1 calls it a phase 2 field.

## Q1. [Product manager] Which day counts as "today" when a departure date is checked

A departure date in the past is refused (FR3.1), but the server does not know the traveler's time zone. In Bogota the UTC date moves to tomorrow at 19:00 local time.

A. Accept a date that is still today somewhere on Earth (UTC-12). A same-day search is never refused wrongly; a date that has just passed may get through and simply find no flights
B. Use the UTC date. Simple, but a traveler in Bogota cannot search for a same-day flight after 19:00
C. Use the local date at the origin airport. Exact, but every airport needs a time zone, which the OurAirports dataset does not contain
X. Other (please specify)

[Answer]: A. Accept a date that is still today somewhere on Earth (UTC-12). A same-day search is never refused wrongly; a date that has just passed may get through and simply find no flights

## Q2. [Architect] Offer details for a real provider: stored result or a new provider call

`GET /api/v1/offers/{offerId}` has two conflicting rules. The contract says the provider is asked again for a fresh price (contract design Q1). Requirements assumption A7 says real-provider offers show the data returned with the search, with no new call, to protect the Ignav allowance.

A. Use the stored search result, with no provider call. Once it leaves the 30-minute cache the answer is `410 /problems/offer-unavailable` and the traveler searches again. SkyRoute Air offers are asked live when they arrive in phase 2
B. Always ask the provider again. The price is fresh, but each view of an offer uses one call of the one-time Ignav allowance
C. Use the stored result while it exists and ask the provider only after it expires
X. Other (please specify)

[Answer]: A. Use the stored search result, with no provider call. Once it leaves the 30-minute cache the answer is `410 /problems/offer-unavailable` and the traveler searches again. SkyRoute Air offers are asked live when they arrive in phase 2

## Q3. [Architect] Counting a real call when several searches run at once

Only successful real calls count (FR4.5). If each search checks the counter, calls, and then counts, several searches at the limit can all pass the check.

A. Reserve one call before calling, in a single atomic step that fails at the limit, and give it back when the call failed or was answered by WireMock. The limit is never passed; a crash in the middle leaves one call counted that was not made
B. Check first and count after the call. Simpler, but the limit can be passed by the number of searches running at that moment; the 10% margin absorbs it for the lifetime and monthly limits, not for the daily cap
X. Other (please specify)

[Answer]: A. Reserve one call before calling, in a single atomic step that fails at the limit, and give it back when the call failed or was answered by WireMock. The limit is never passed; a crash in the middle leaves one call counted that was not made

## Q4. [Operations engineer] Searching while Redis is down

Redis holds both the cache and the quota counters, so without it the service cannot know how many real calls are left. It also cannot tell beforehand whether the adapter will make a real call or use WireMock.

A. Do not call a provider that has a quota. In phase 1 the search answers `503 /problems/no-provider-available`. No real call is ever made uncounted, but local WireMock searches stop too
B. Call the provider without cache or counting. Searches keep working, but real calls made during the outage are not counted
X. Other (please specify)

[Answer]: A. Do not call a provider that has a quota. In phase 1 the search answers `503 /problems/no-provider-available`. No real call is ever made uncounted, but local WireMock searches stop too

## Ambiguity check

- Q2 and C1: the offer endpoint keeps its address and parameters; only the meaning of "fresh price" changes for real providers. C1 and `docs/04` are updated in this Unit.
- Q3 and FR4.5: a call that timed out is given back too, because only successful calls count. Ignav may still have charged it; the 10% margin covers that.
- Q4 and Q2: offer details also need Redis, so they answer `503` while it is down. Airport suggestions do not use Redis and keep working.

## Consolidated Summary Confirmation

- Dates: a departure is accepted from today at UTC-12 up to 330 days after today in UTC; a return is on or after the departure (Q1, FR3.1).
- Offer details: answered from the stored search with no provider call; `410` once it is gone or when the passengers differ from that search, `404` for an ID that is not an offer ID (Q2).
- Quota: the cache is read first; then one call is reserved in one atomic step against the lifetime, monthly and daily limits; it is given back when the call failed, timed out or used WireMock (Q3).
- Redis down: no provider is called; searches and offer details answer `503`; airports keep working. If only storing the result fails, the offers are still returned (Q4).
- Cache: 30 minutes per provider and search, currency included. An answer with no flights is stored; a failed one is not. After switching Ignav from WireMock to real calls, stored results must be cleared; the README says how.
- Prices: the provider's own price is stored and converted when answering, rounded once, half-even, and marked `approximatePrice`. An offer in a currency missing from the rate file is left out, logged and counted.
- Provider result: `OK`, `TIMEOUT` after 3 s, `ERROR` for any other failure, or `SKIPPED_QUOTA`. With one provider, a failure answers `503`; a quota skip answers `200` `PARTIAL` with no offers (D4).
- Order: price, then departure time, then offer ID. No grouping or tags before phase 2.
- Airports: OurAirports airports with an IATA code and scheduled service, bundled with the service; up to 10, exact code first, then code, city and name; an empty list under 2 characters.
- Contract C1 is corrected first: `approximatePrice`, `fromCache` from phase 1, and short airport queries allowed.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

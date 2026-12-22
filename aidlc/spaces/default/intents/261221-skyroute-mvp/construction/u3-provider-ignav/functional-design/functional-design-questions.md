# Functional Design - u3-provider-ignav - Questions

Inputs read: `inception/units-generation/unit-of-work.md` (U3), `unit-of-work-story-map.md` (US2.4, US2.6), `inception/user-stories/stories.md` (AC2.4.1 to AC2.4.3, AC2.6.1 to AC2.6.5), `inception/requirements-analysis/requirements.md` (FR4, FR7.1, A7), `inception/domain-design/components.md` (IgnavAdapter), `inception/contract-design/contract-summary.md` (C1, C2), `inception/delivery-planning/bolt-plan.md` (B3), `docs/03` and `docs/04`, `contracts/openapi/provider-internal.yaml`, U2's answers and rules, the phase 0 stub in `providers/provider-ignav/`, and Ignav's public documentation, OpenAPI file (`https://ignav.com/api/openapi.json`) and terms, read on 2026-12-22 without a key and without a billable call.

Already settled and not asked again:
- The key is read from `IGNAV_API_KEY` only. Without it, the Unit is built and tested against WireMock and the real-key demo is recorded as pending (delivery planning Q4, your request).
- Real calls are off by default, and the reservation in `search-service` (ADR 0007, U2 BR5.1 to BR5.7) covers every real call (your request).
- No retry and no circuit breaker in this Unit: they arrive in phase 2 with F2-3.
- Offer details come from the stored search, with no provider call (U2 Q2).

What Ignav's documentation says that our documents do not:
- A search answer holds no booking link. Links come from a second operation, and each successful lookup uses one request of the same one-time allowance of 1,000. `docs/03`, `docs/04`, FR4.6 and AC2.4.2 say the link comes with the search at no extra call.
- The currency follows a country setting (`market`): US gives USD, ES gives EUR and CO gives COP.
- Fares sold only by travel agencies are left out unless they are asked for.

## Q1. [Product manager] Where the "Book on Ignav" link comes from

Ignav charges one request of the one-time 1,000 for each booking link, so the documented behavior (link with the search, no extra call) is not possible. US2.4 needs a link, and US2.6 needs the allowance protected.

A. Ask for the link only when the traveler presses "Book on Ignav". The press goes through `search-service`, reserves a call like a search does, and the link is stored so a repeated press costs nothing. This Unit then also changes `search-service` and both contracts, and corrects FR4.6, AC2.4.2, `docs/03` and `docs/04`
B. No links in this Unit. Every Ignav offer shows "Link unavailable" and no request is spent on links. US2.4 is not met for Ignav
C. Send the traveler to a general flight search page built from the route and dates, with no Ignav call. Free, but it is not the offer that was shown and the traveler has to find the flight again
X. Other (please specify)

[Answer]: A. Ask for the link only when the traveler presses "Book on Ignav". The press goes through `search-service`, reserves a call like a search does, and the link is stored so a repeated press costs nothing. This Unit then also changes `search-service` and both contracts, and corrects FR4.6, AC2.4.2, `docs/03` and `docs/04`

## Q2. [Product manager] Which country Ignav prices are asked for

Ignav prices in the currency of the country it is asked for. The stored search is already separate per currency, so neither option uses more calls.

A. Follow the traveler's currency: USD asks for the US, EUR for Spain, COP for Colombia. Prices are normally Ignav's own and not marked "approx."; the fare can differ a little between countries
B. Always ask for the US and convert with our fixed rates. The same base fare for everyone, but every EUR and COP price is marked "approx."
X. Other (please specify)

[Answer]: A. Follow the traveler's currency: USD asks for the US, EUR for Spain, COP for Colombia. Prices are normally Ignav's own and not marked "approx."; the fare can differ a little between countries

## Q3. [Product manager] Fares sold only by travel agencies

By default Ignav leaves out fares that only agencies sell. Including them can show lower prices, and the link then may lead to an agency instead of the airline.

A. Airline fares only (Ignav's default), kept as a setting that can be changed later
B. Include agency fares too
X. Other (please specify)

[Answer]: A. Airline fares only (Ignav's default), kept as a setting that can be changed later

## Ambiguity check

- Q1 and AC2.4.2 disagree on purpose: a press now makes at most one provider call per offer. FR4.6, AC2.4.2, A7's wording, `docs/03` and `docs/04` are corrected in this Unit.
- Q1 and US2.6: links and searches share Ignav's one allowance, so they share the same counters and limits.
- Q2: Ignav says a country "usually" answers in its currency. An answer in another currency is still converted and marked "approx." by `search-service`, as today.
- Not stated by Ignav, so assumed until the real key is available: the price is the total for all passengers; an answer the adapter stopped waiting for may have been charged; how long an itinerary ID stays valid.

## Consolidated Summary Confirmation

- Booking link: asked for only when the traveler presses "Book on Ignav". The press goes through `search-service`, which reserves a call first, with the same lifetime, daily and failed-call limits as a search (Q1).
- Repeated press: the link is kept as long as the stored search (at most 30 minutes) and answers again with no call. Two presses at the same moment make one call. After that time the answer is `410` and the traveler searches again (Q1).
- Which link: the airline's own link that covers the whole trip, preferring one that preselects the flights. If Ignav has none, or sells a round trip only as two separate purchases, the page shows "Link unavailable" (Q1, Q3).
- No link because the quota is used up or Ignav fails: the press answers with a clear error and the results stay on screen; no link is guessed (Q1).
- Contracts: the internal and public contracts each gain one booking-link operation, and an offer says that its link is available on request. The button that uses it is built in U4 (Q1).
- Price country: USD asks for the US, EUR for Spain, COP for Colombia. Any answer in another currency is converted and marked "approx." as today (Q2).
- Fares: airline fares only, with one adapter setting to include agencies later (Q3).
- Real calls: off by default. One switch chooses between WireMock and Ignav's real address, so a real call can never be reported as simulated. The adapter does not start when real calls are on without `IGNAV_API_KEY`, or when the WireMock address points at Ignav.
- Mapping: outbound and return become two slices; the marketing carrier and flight number are shown; infants travel on a lap; prices are read as decimals and taken as the total for all passengers. The last point is an assumption to check with the first real calls.
- Bad data: an itinerary with a missing ID, price, carrier, flight number or time is left out and logged; the others are kept. Prices Ignav marks "unverified" are kept when above 0.
- Answers: no flights, an unknown route or a date Ignav does not sell yet is an empty result, not an error. Any other failure is a provider error, with no retry in this Unit.
- Tests use WireMock only, built from Ignav's published specification. The real-key demo stays pending until the key exists.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

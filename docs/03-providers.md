# 03 - Providers

Every provider is integrated through an **adapter** (one microservice per provider) that implements the same internal contract (see [API contracts](04-api-contracts.md#internal-provider-contract)). Adding a provider means creating a new adapter and registering it in `search-service`, with no changes elsewhere.

## Summary

| Provider | Type | Data | Booking | Cost for this project | Phase |
| --- | --- | --- | --- | --- | --- |
| **Ignav** | Real | Real one-way and round-trip fares, booking links | Redirect (`REDIRECT`) | 1,000 free requests in total (a one-time allowance, not monthly), then pay per use | 1 |
| **SerpApi - Google Flights** | Real | Google Flights fares | Redirect (`REDIRECT`) | Free plan with 250 searches per month | 2 |
| **SkyRoute Air** | Simulated (in-house) | Routes, schedules, dynamic pricing and seat inventory | Full booking (`DIRECT`) | Free | 2 (search), 3 (booking) |
| **Duffel (test mode)** | Real (sandbox) | Offers from test airlines (including "Duffel Airways"); prices are not real | Test order (`DIRECT`) | Free in test mode | 4 |

The project spends nothing on providers: real calls are budgeted with the quota rules below, and no paid plan is used.

> Pricing and limits were checked in December 2026. Verify them on each provider's site before integrating.
> The Amadeus Self-Service APIs were shut down in July 2026, so they are not used.

In the `local` and `test` profiles, `provider-ignav` and `provider-serpapi` call WireMock by default; a real call happens only when a per-provider setting enables it (`IGNAV_REAL_API=true` for Ignav, together with its key). Automated tests never call a real provider API.

## Ignav

- Endpoints used: one-way search, round-trip search and booking links.
- A search answer has no link. The "Book on..." link of an offer is asked for once, when the traveler presses the button, because each lookup uses the allowance like a search. Of the links Ignav gives, one airline link for the whole trip is chosen, the exact flight first and then the cheapest; agencies are used only when a setting allows them.
- Authentication: API key header, read from an environment variable. Ignav's address is fixed in the code, and only the adapter receives the key.
- Role in SkyRoute: primary source of real fares and of the "Book on..." links.
- By default `provider-ignav` talks to a WireMock stand-in, whose answers are checked against Ignav's published specification.

Until `provider-serpapi` (F2-2) and `skyroute-air` (F2-1) exist, two more stand-ins in the local stack answer in their place with invented offers. Each site has a switch (`PROVIDER_SERPAPI_ACTIVE`, `PROVIDER_SKYROUTE_AIR_ACTIVE`), and both are switched off before real calls to Ignav, so that no invented price is shown beside a real one.

## SerpApi - Google Flights

- SerpApi `google_flights` engine.
- Role in SkyRoute: second real source, used to **compare** the same flight across providers.
- It has the smallest quota: it is called only on a cache miss and is disabled automatically when it approaches its monthly limit.

## Duffel (test mode)

- Test access token (`duffel_test_...`).
- Flow: offer request, offers, order. It exercises a real booking API with sandbox airlines and no real money.
- Role in SkyRoute: second `DIRECT` provider in phase 4, so the booking saga supports more than one airline.
- Its offers are labeled **"Sandbox"** in the UI so they are not mistaken for real prices.

## SkyRoute Air (simulated airline)

An in-house service that behaves like an airline reservation system:

- **Route network** across about 15 airports (BOG, MDE, CTG, CLO, MAD, MIA, JFK, MEX, LIM, SCL, GRU, EZE, PTY, CUN, LAX) with generated daily schedules.
- **Per-flight inventory**: aircraft seat maps (for example, an A320 with 30 rows of 6 seats), seat types (window, aisle, exit row) and surcharges.
- **Dynamic pricing**: base fare per route multiplied by a load factor and an advance-purchase factor, in USD.
- **Seat holds**: all seats of a booking are held together or not at all; a booking's hold lasts 10 minutes and each held seat stays reserved for 10 minutes 30 seconds, so a payment started in time can finish ([ADR 0008](adr/0008-hold-expiry-split.md)). Ticketing on confirmation returns a 6-character record locator (PNR).
- **Configurable chaos mode** for resilience testing: artificial latency and error rate set through environment variables.

## Caching and quota strategy

| Parameter | Initial value |
| --- | --- |
| Stored-result key | `search:v2:{provider}:{fingerprint}`. The fingerprint is the SHA-256 of the provider, origin, destination, both dates, each passenger count, cabin and currency; `v2` is the version of the stored format |
| Booking links | `search:link:v1:{provider}:{fingerprint}:{offer hash}`, kept until its search expires; `search:claim:v1:{provider}:{storing ID}:{offer hash}` marks a lookup that is running, for a few seconds |
| Counters | One hash per provider without expiry, `quota:{provider}`, with the fields `lifetime`, `month:{yyyy-MM}`, `day:{yyyy-MM-dd}` and `failed:{yyyy-MM-dd}` (UTC) |
| TTL for Ignav and SerpApi | 30 min |
| TTL for Duffel (phase 4) | 10 min |
| TTL for SkyRoute Air | No cache (live inventory) |
| Ignav quota | Lifetime counter plus the calls already used that it does not hold (`IGNAV_CALLS_ALREADY_USED`, default 0); when the sum reaches 90% of the configured total (default 1,000) Ignav is skipped until the setting is raised |
| SerpApi quota | Monthly counter (UTC); at 90% of the configured monthly limit (default 250) SerpApi is skipped until the next month |
| Daily cap | Each real provider has a configurable cap on real calls per UTC day; when reached it is skipped until the next day (default 30 for Ignav and 30 for SerpApi) |
| Failed-call limit | A configurable number of failed calls per UTC day (default 30 for Ignav and 30 for SerpApi); when reached the provider is skipped until the next day, which protects a provider that keeps failing. A call that was sent counts in the other limits too |

- Every real call that was sent counts, also when it times out or the provider answers an error. Cache hits and WireMock calls never count: each adapter answer says whether a real call was sent.
- `search-service` **reserves** a call before making it: one step in Redis checks every limit and counts the call, so searches at the same time cannot pass a limit together ([ADR 0007](adr/0007-provider-quotas-in-search-service.md)). Afterwards it **settles** the reservation: a real call that was sent stays counted, whatever came back; a call that never reached the provider (for example, connection refused) and a simulated one are given back, and count as failed when they failed at the adapter. When nobody can say whether it was sent, the call stays counted.
- Searches and booking-link lookups share the counters. At a limit a lookup answers `503 /problems/provider-paused`; a link already looked up is still given.
- A search call that failed fast is repeated once, and the repeated call reserves and settles its own call, so both count when both were sent.
- When Redis cannot be reached no provider with a limit is called, because its allowance cannot be checked. SkyRoute Air has none and still answers.
- A skipped provider appears in the answer with status `SKIPPED_QUOTA`.
- When every provider is skipped for quota, the search answers `200` with status `PARTIAL` and no offers, and the page says the flight sites are paused to protect free usage limits.
- Quotas and TTLs are configured per provider in `search-service` (`application.yml`), not in code.

## Normalization and de-duplication

1. Each adapter returns offers in the **common model** (`Offer`).
2. `search-service` computes an **itinerary fingerprint**: the carrier the ticket is sold under, the flight number, and the local departure date and time of each segment. Zeros at the start of the number are ignored. A flight sold under two numbers is therefore two cards, and an offer whose carrier or number has an unusual form is shown but never grouped.
3. Offers with the same fingerprint are grouped: the cheapest is shown along with every other provider and its lowest price ("Available on 3 sites from USD 1,250").
4. Currency: prices are shown in the requested currency, USD, EUR or COP. Adapters return each provider's own currency; `search-service` converts with the fixed rates of the shared rate file, rounds half-even to the currency's minor unit (2 decimals for USD and EUR, 0 for COP) and flags converted prices `approximatePrice: true`, shown as "approx." in the UI. Prices are compared after the conversion.
5. The offers are ordered best first: price counts 60%, duration 30% and stops 10%, each compared with the best value in the answer. The best, the cheapest and the fastest offer are tagged.

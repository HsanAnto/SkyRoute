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

In the `local` and `test` profiles, `provider-ignav` and `provider-serpapi` call WireMock by default; a real call happens only when a per-provider setting enables it. Automated tests never call a real provider API.

## Ignav

- Endpoints used: one-way search and round-trip search. The "Book on..." link comes with the search results, so no extra call is made for it.
- Authentication: API key header, read from an environment variable.
- Role in SkyRoute: primary source of real fares and of the "Book on..." links.
- In phase 0 `provider-ignav` is a stub that only talks to a WireMock stand-in, for the walking skeleton.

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
| Stored-result key | `search:v1:{provider}:{fingerprint}`. The fingerprint is the SHA-256 of the provider, origin, destination, both dates, each passenger count, cabin and currency; `v1` is the version of the stored format |
| Counters | One hash per provider without expiry, `quota:{provider}`, with the fields `lifetime`, `month:{yyyy-MM}`, `day:{yyyy-MM-dd}` and `failed:{yyyy-MM-dd}` (UTC) |
| TTL for Ignav and SerpApi | 30 min |
| TTL for Duffel (phase 4) | 10 min |
| TTL for SkyRoute Air | No cache (live inventory) |
| Ignav quota | Lifetime counter; at 90% of the configured total (default 1,000) Ignav is skipped until the setting is raised |
| SerpApi quota | Monthly counter (UTC); at 90% of the configured monthly limit (default 250) SerpApi is skipped until the next month |
| Daily cap | Each real provider has a configurable cap on real calls per UTC day; when reached it is skipped until the next day (default 30 for Ignav) |
| Failed-call limit | A configurable number of failed calls per UTC day (default 30 for Ignav); when reached the provider is skipped until the next day, because a call that failed here may still have used the allowance |

- Only successful real calls count. Cache hits and WireMock calls never count: each adapter answer says whether the call was real.
- `search-service` **reserves** a call before making it: one step in Redis checks every limit and counts the call, so searches at the same time cannot pass a limit together ([ADR 0007](adr/0007-provider-quotas-in-search-service.md)). Afterwards it **settles** the reservation: a successful real call stays counted; a simulated call and one that never reached the adapter are given back; a failed call is given back and counted as failed. When the outcome is unknown the call stays counted.
- When Redis cannot be reached no provider is called, because its allowance cannot be checked.
- A skipped provider appears in the answer with status `SKIPPED_QUOTA`.
- When every provider is skipped for quota, the search answers `200` with status `PARTIAL` and no offers, and the page says the flight sites are paused to protect free usage limits.
- Quotas and TTLs are configured per provider in `search-service` (`application.yml`), not in code.

## Normalization and de-duplication

1. Each adapter returns offers in the **common model** (`Offer`).
2. `search-service` computes an **itinerary fingerprint**: operating carrier, flight numbers, and departure date and time of each segment.
3. Offers with the same fingerprint are grouped: the cheapest is shown along with every provider and its price ("Available on 3 sites from USD 1,250").
4. Currency: prices are shown in the requested currency, USD, EUR or COP. Adapters return each provider's own currency; `search-service` converts with the fixed rates of the shared rate file, rounds half-even to the currency's minor unit (2 decimals for USD and EUR, 0 for COP) and flags converted prices `approximatePrice: true`, shown as "approx." in the UI.

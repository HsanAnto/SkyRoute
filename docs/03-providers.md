# 03 - Providers

Every provider is integrated through an **adapter** (one microservice per provider) that implements the same internal contract (see [API contracts](04-api-contracts.md#internal-provider-contract)). Adding a provider means creating a new adapter and registering it in `search-service`, with no changes elsewhere.

## Summary

| Provider | Type | Data | Booking | Cost for this project |
| --- | --- | --- | --- | --- |
| **Ignav** | Real | Real one-way and round-trip fares, booking links | Redirect (`REDIRECT`) | 1,000 free requests, then pay per use |
| **SerpApi - Google Flights** | Real | Google Flights fares | Redirect (`REDIRECT`) | Free plan with 250 searches per month |
| **Duffel (test mode)** | Real (sandbox) | Offers from test airlines (including "Duffel Airways"); prices are not real | Test order (`DIRECT`) | Free in test mode |
| **SkyRoute Air** | Simulated (in-house) | Routes, schedules, dynamic pricing and seat inventory | Full booking (`DIRECT`) | Free |

> Pricing and limits were checked in December 2026. Verify them on each provider's site before integrating.
> The Amadeus Self-Service APIs were shut down in July 2026, so they are not used.

## Ignav

- Endpoints used: one-way search, round-trip search, booking links and airports.
- Authentication: API key header.
- Role in SkyRoute: primary source of real fares and of the "Book on..." links.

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
- **Dynamic pricing**: base fare per route multiplied by a load factor and an advance-purchase factor.
- **Seat holds** with expiration (10 minutes) and ticketing on confirmation.
- **Configurable chaos mode** for resilience testing: artificial latency and error rate set through environment variables.

## Caching and quota strategy

| Parameter | Initial value |
| --- | --- |
| Cache key | `search:{provider}:{origin}:{destination}:{departureDate}:{returnDate}:{passengers}:{cabin}` |
| TTL for Ignav and SerpApi | 30 min |
| TTL for Duffel | 10 min |
| TTL for SkyRoute Air | No cache (live inventory) |
| Quota counter | `quota:{provider}:{yyyy-MM}` in Redis, incremented on every successful call |
| Quota cut-off | At 90% of the configured monthly limit the provider moves to `QUOTA_EXHAUSTED` and is skipped until the next month |

Quotas and TTLs are configured per provider in `search-service` (`application.yml`), not in code.

## Normalization and de-duplication

1. Each adapter returns offers in the **common model** (`Offer`).
2. `search-service` computes an **itinerary fingerprint**: operating carrier, flight numbers, and departure date and time of each segment.
3. Offers with the same fingerprint are grouped: the cheapest is shown along with every provider and its price ("Available on 3 sites from USD 1,250").
4. Currency: prices are shown in the requested currency; if a provider does not support it, a fixed configurable rate is applied (phase 1) and the price is flagged as approximate.

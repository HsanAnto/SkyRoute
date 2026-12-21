# ADR 0002 - Real providers and a simulated airline

**Status:** Accepted
**Date:** 2026-12-20

## Context
A flight comparison product needs flight data. The Amadeus Self-Service APIs were shut down in July 2026. The real APIs available to individual developers have limited free quotas and do not allow issuing real tickets without commercial agreements.

## Decision
- Real fares: **Ignav** (primary) and **SerpApi Google Flights** (comparison), with booking by redirect.
- Booking flow against a real API: **Duffel** in test mode.
- Full booking with inventory: **SkyRoute Air**, an in-house simulated airline.
- All providers sit behind a common internal contract (adapters).

## Consequences
- Positive: real data in search and a complete, demonstrable booking flow.
- Positive: provider independence; replacing one provider does not affect the rest.
- Negative: limited quotas, which require caching and quota control.
- Negative: Duffel test-mode offers do not carry real prices, so they are labeled "Sandbox".

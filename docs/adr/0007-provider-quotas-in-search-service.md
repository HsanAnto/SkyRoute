# ADR 0007 - Provider quotas enforced in search-service

**Status:** Accepted
**Date:** 2026-12-21, amended 2026-12-22 (see "Amendment" and "Addition")

## Context
The real providers have small free allowances: Ignav gives 1,000 requests in total (a one-time allowance, not monthly) and SerpApi 250 searches per month. The project spends nothing on providers, so each real provider also needs a daily cap. A provider skipped for quota must still appear in the search answer as `SKIPPED_QUOTA`, and only successful real calls may count: cache hits and WireMock answers must not use the allowance.

## Decision
`search-service` keeps the lifetime (Ignav), monthly (SerpApi, UTC month) and daily counters in its Redis and checks them before calling a provider. It skips a provider at 90% of its total or monthly limit, or when its daily cap is reached. Each adapter answer says whether the call was real or served by WireMock, and `search-service` counts a call only when it was real and successful. Limits are configuration, not code.

## Amendment (2026-12-22, u2-search-service)
Counting a call after it ends lets searches at the same time pass a limit together, so a call is now counted before it is made:

- **Reserve**: one step in Redis checks every limit and counts the call, or changes nothing.
- **Settle**: a successful real call stays counted. A simulated call, or one that never reached the adapter, is given back. A failed call is given back and counted as failed.
- **Unknown outcome**: when it is not known whether the allowance was used, the call stays counted, which is the safe side. An answer that starts with success and then breaks off is such a case, for searches and links.
- **Failed calls**: a provider is also skipped after 30 failed calls in a UTC day (configurable), because the provider may still charge them.
- **Redis down**: a provider with a quota is not called.

This replaces "counts a call only when it was real and successful" above.

## Addition (2026-12-22, u3-provider-ignav)
Ignav gives the booking link of an offer in a separate request that uses the same allowance. A link lookup therefore reserves and settles in the same counters as a search, and it is made only when a traveler asks for the link. One step in Redis gives the lookup of an offer to one request, so many requests at once use one call. A link already looked up is given also when a limit was reached.

## Consequences
- Positive: one place decides which providers are called, so a skip costs no network call; the provider status in the search answer and the quota metrics read the same counters.
- Positive: adapters stay thin and stateless.
- Negative: a counter lost in Redis would allow extra real calls, so phase 1 adds Redis persistence for the counters and a documented manual reset procedure.
- Security: an adapter cannot be called around the quota from the browser, because only `search-service` calls adapters and adapters are not routed by the gateway.

## Alternatives rejected
- Each adapter counts and refuses: every adapter would need its own store and would still be called (one network hop) just to say it was skipped, and the counters would be spread across services.

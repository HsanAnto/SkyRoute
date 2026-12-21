# ADR 0007 - Provider quotas enforced in search-service

**Status:** Accepted
**Date:** 2026-12-21

## Context
The real providers have small free allowances: Ignav gives 1,000 requests in total (a one-time allowance, not monthly) and SerpApi 250 searches per month. The project spends nothing on providers, so each real provider also needs a daily cap. A provider skipped for quota must still appear in the search answer as `SKIPPED_QUOTA`, and only successful real calls may count: cache hits and WireMock answers must not use the allowance.

## Decision
`search-service` keeps the lifetime (Ignav), monthly (SerpApi, UTC month) and daily counters in its Redis and checks them before calling a provider. It skips a provider at 90% of its total or monthly limit, or when its daily cap is reached. Each adapter answer says whether the call was real or served by WireMock, and `search-service` counts a call only when it was real and successful. Limits are configuration, not code.

## Consequences
- Positive: one place decides which providers are called, so a skip costs no network call; the provider status in the search answer and the quota metrics read the same counters.
- Positive: adapters stay thin and stateless.
- Negative: a counter lost in Redis would allow extra real calls, so phase 1 adds Redis persistence for the counters and a documented manual reset procedure.
- Security: an adapter cannot be called around the quota from the browser, because only `search-service` calls adapters and adapters are not routed by the gateway.

## Alternatives rejected
- Each adapter counts and refuses: every adapter would need its own store and would still be called (one network hop) just to say it was skipped, and the counters would be spread across services.

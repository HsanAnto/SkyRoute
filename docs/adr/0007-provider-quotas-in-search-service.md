# ADR 0007 - Provider quotas enforced in search-service

**Status:** Accepted
**Date:** 2026-12-21, amended 2026-12-22 (see "Amendment", "Addition" and "Second amendment") and 2026-12-28 (see "Calls already used" and "Retry and sites without a limit")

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

## Second amendment (2026-12-22, after the phase 1 demo)
Two of the first four real calls reached our time limit. They were given back, although Ignav may have charged them, so the counter could show more allowance than was left. The rule is now whether the request was **sent**, not whether it succeeded:

- **Counts**: every real call that was sent, whatever came back: an offer, an error status, an offer the provider no longer knows, a timeout or a lost connection.
- **Given back**: a call that never reached the provider (connection refused, unknown address, connect timeout) and a simulated one.
- **Unknown**: when `search-service` loses the answer of the adapter, it cannot know whether the call was sent, so the call stays counted. This is true for simulated calls too, which can use up a little of the counter but never lose count of a real one.

The adapter says `realCall: true` in its `502` and `410` answers when a real call was sent. The limit of 30 failed calls a day now stops only calls that did not use the allowance; the daily cap covers the others. This replaces "Settle" and "Failed calls" of the first amendment.

Alternative rejected: giving back error statuses such as 429 or 500, which Ignav may not charge. Ignav does not say so, and counting too much is safer than counting too little.

## Calls already used (2026-12-28, u7-multi-provider-search)
The lifetime counter can hold fewer calls than Ignav has received: calls were made outside SkyRoute, or the data of Redis was lost. The setting `IGNAV_CALLS_ALREADY_USED` (default 0) holds the difference, and the lifetime use is the counter **plus** the setting everywhere: in the check of the 90% cut-off, in the metric and in the README. The check stays one step in Redis, which receives the cut-off minus the setting. The setting is never written to Redis and does not touch the monthly, daily and failed counts.

This replaces the documented manual reset procedure of the counter named below. Alternative rejected: writing the counter by hand, because nobody sees afterwards that it was done, and doing it twice counts the same calls twice.

## Retry and sites without a limit (2026-12-28, u7-multi-provider-search)
A search call that failed fast is repeated once. The first call is settled before the second one is reserved, and the second reserves and settles like any other call, so a retry can never pass a limit and both calls count when both were sent. When the limit is reached between the two, the site keeps the result of the first call.

A site without a limit (SkyRoute Air) reserves nothing, so it is also called when Redis cannot be reached.

Alternative rejected: one reservation for both calls, because the second real call would not be counted.

## Consequences
- Positive: one place decides which providers are called, so a skip costs no network call; the provider status in the search answer and the quota metrics read the same counters.
- Positive: adapters stay thin and stateless.
- Negative: a counter lost in Redis would allow extra real calls, so phase 1 adds Redis persistence for the counters and a documented manual reset procedure.
- Security: an adapter cannot be called around the quota from the browser, because only `search-service` calls adapters and adapters are not routed by the gateway.

## Alternatives rejected
- Each adapter counts and refuses: every adapter would need its own store and would still be called (one network hop) just to say it was skipped, and the counters would be spread across services.

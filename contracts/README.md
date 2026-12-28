# Contracts

The only thing SkyRoute services share (ADR 0004, project rule): OpenAPI specs in `openapi/`, schemas of shared configuration files in `config/` and JSON Schemas for events in `events/`. A contract is written or changed here before the code that implements it, in the same pull request (project rule: contract first). Adapters and the public API are validated against these files by contract tests in each service (team Testing Posture).

| File | Contract | Owner | Consumers |
| --- | --- | --- | --- |
| `openapi/public-search.yaml` | C1 public search API, plus the C8 gateway answers on `POST /searches` | search-service (U2); gateway answers owned by api-gateway (U1) | frontend |
| `openapi/provider-internal.yaml` | C2 internal provider contract | search-service (U2) | every provider adapter (implements it), search-service (calls it) |
| `config/exchange-rates.schema.yaml` | C7 exchange rates, the schema of `infra/config/exchange-rates.yaml` | search-service (U2) | search-service; booking-service in phase 3 |

Later Units add C3 to C6 here.

## Shared conventions

- JSON in `camelCase`.
- ISO-8601 dates (`2027-03-10`) and instants (`2027-03-10T15:35:00Z`); local flight times as `2027-03-10T15:35` without offset (airport local time).
- Money as `{ "amount": "1250.00", "currency": "USD" }`: the amount is a decimal string, never a JSON number, and a `BigDecimal` in Java.
- Every error is RFC 9457 Problem Details with media type `application/problem+json` and a `correlationId` member.
- Public APIs are versioned in the path (`/api/v1`); internal ones under `/internal/v1`.
- Additive changes keep the version; consumers ignore unknown fields and treat unknown enum values as a generic case. A breaking change needs a new path version served beside the old one.

## C8. Gateway headers

| Header | Set by | Rule |
| --- | --- | --- |
| `X-Correlation-Id` | The browser on every call; the gateway when absent or malformed | See the rules below (FR16.1) |
| `X-User-Id` | Gateway, from the JWT `sub` claim, on authenticated routes only (phase 3) | Services trust it only from the gateway network; any value sent by the browser is removed by the gateway |
| `Authorization` | Browser (phase 3) | Validated by the gateway; services do not re-validate in the MVP |
| `X-Search-Summary` | search-service, on the answer to a valid `POST /searches`, `200` or `503` | Internal: the gateway reads it to measure the search and removes it from every answer, so it never reaches the browser. See the values below |

Values of `X-Search-Summary`, exactly one of four, without spaces: `ONE_WAY;LIVE`, `ONE_WAY;STORED`, `ROUND_TRIP;LIVE`, `ROUND_TRIP;STORED`. A return date makes a round trip. `STORED` means that at least one active provider can be stored and that every such provider answered from the store; SKYROUTE_AIR is always live and does not count.

Correlation ID rules:

1. The value is a UUID in lowercase canonical form (8-4-4-4-12 hexadecimal).
2. The gateway keeps an incoming well-formed UUID in any case as the same UUID value, normalized to lowercase.
3. A missing value, or anything else (wrong length, non-hexadecimal, control characters, longer than 36 characters), is replaced by a new lowercase UUID v4. The rejected value is never logged, traced or echoed.
4. The kept value is forwarded unchanged on every downstream HTTP call (and, from phase 3, in every event envelope), written in every log line as `correlationId`, added to every span as `correlation.id`, and echoed in the `X-Correlation-Id` response header of every answer, Problem Details included, where it also appears as the `correlationId` member.

## Problem types

| Type | Status | Raised by | When |
| --- | --- | --- | --- |
| `/problems/validation` | 400 | All | A field is invalid; `errors[]` names each field |
| `/problems/idempotency-key-missing` | 400 | C4, C5 | Mutation without `Idempotency-Key` |
| `/problems/idempotency-key-reused` | 422 | C4, C5 | Same key, different body (FR11.2) |
| `/problems/unauthorized` | 401 | Gateway | Missing or invalid JWT (FR9.2) |
| `/problems/not-found` | 404 | All | Unknown ID, or another user's booking (FR9.3) |
| `/problems/no-provider-available` | 503 | C1 | No provider answered and not all were skipped for quota (FR3.4), providers left alone after repeated failures included; for a booking link, the lookup failed; for the details of a provider asked live (SKYROUTE_AIR), it failed or did not answer in time |
| `/problems/provider-paused` | 503 | C1 (search-service) | On `POST /offers/{offerId}/booking-link`, the provider reached one of its usage limits |
| `/problems/payload-too-large` | 413 | C1 (search-service) | The body of `POST /searches` or `POST /offers/{offerId}/booking-link` is over 16 KB |
| `/problems/service-unavailable` | 503 | Gateway (C8), C1 (search-service) | The routed service cannot be reached or has no free connection; on `GET /offers/{offerId}` and `POST /offers/{offerId}/booking-link`, the store of search-service does not answer |
| `/problems/upstream-timeout` | 504 | Gateway (C8) | The routed service did not answer within the route timeout (13.5 s for search-service) |
| `/problems/offer-unavailable` | 410 | C1 (search-service), C2, C4 | C1: the stored search is gone, does not hold the offer, or was made for other passengers; for a booking link, and for the details of a provider asked live, also when the provider no longer knows the offer. C2, C4: the offer no longer exists at the provider |
| `/problems/seat-unavailable` | 409 | C2, C4 | A requested seat is taken; `seats[]` names them (FR10.3) |
| `/problems/invalid-booking-state` | 409 | C4 | The action is not allowed in the current state |
| `/problems/payment-in-progress` | 409 | C4 | Cancel while `PAYMENT_PENDING` |
| `/problems/hold-expired` | 409 | C4 | Pay after the hold expired |
| `/problems/provider-error` | 502 | C2 | The provider failed or answered badly |

## Timeouts (total time, connect included)

| Caller to callee | Timeout | Answer on expiry |
| --- | --- | --- |
| provider adapter to its provider | Ignav: 12 s for a search, 6 s for a booking link | `502 /problems/provider-error` |
| search-service to a provider adapter (C2) | Ignav: 12.3 s for a search, 6.3 s for a booking link. SerpApi and SkyRoute Air: 4 s for a search. SkyRoute Air: 4 s for the live check of an offer. The time of a search includes one repeated call | the provider counts as failed; with no provider left, `503 /problems/no-provider-available` |
| api-gateway to search-service | 13.5 s | `504 /problems/upstream-timeout` |
| api-gateway to any other service | 4 s | `504 /problems/upstream-timeout` |
| api-gateway, search-service unreachable or no free connection | 1 s to connect, 500 ms for a free connection | `503 /problems/service-unavailable` |
| browser to api-gateway | 15 s | the frontend shows its error state |

# 04 - API contracts

The contracts live in `contracts/openapi/*.yaml`, `contracts/events/*.schema.json` and `contracts/config/`. Each one is written or changed before the code that implements it, in the same pull request. Phase 0 contains `contracts/openapi/public-search.yaml` (search and the gateway headers) and `contracts/openapi/provider-internal.yaml` (the internal provider search); the others are added by the phase that builds them. This document is the overview.

Conventions: JSON, `camelCase`, ISO-8601 dates (`2027-03-10`) and instants (`2027-03-10T15:35:00Z`), local flight times without offset (`2027-03-10T15:35`, airport local time), money as `{ "amount": "1250.00", "currency": "USD" }` (amount as a string to avoid precision loss; currencies `USD`, `EUR` and `COP`), errors as **RFC 9457 Problem Details** (`application/problem+json`), version in the path (`/api/v1`). Every request and response carries `X-Correlation-Id`.

Changes: additive changes (a new optional field, a new operation, a new enum value consumers can ignore) keep the version; consumers ignore unknown fields. A breaking change needs a new path version served beside the old one until every consumer has moved.

## Public API (through `api-gateway`)

| Method | Path | Auth | Description | Phase |
| --- | --- | --- | --- | --- |
| GET | `/api/v1/airports?query=bog` | No | Airport autocomplete: up to 10 airports; queries under 2 characters return an empty list | 1 |
| POST | `/api/v1/searches` | No | Runs a search and returns unified offers | 0 (stub), 1 |
| GET | `/api/v1/offers/{offerId}` | No | Offer details from the stored search, in the requested currency (`currency`, `adults`, `children`, `infants` as query parameters); an offer of SkyRoute Air, which is never stored, is asked live | 1, live from 2 |
| POST | `/api/v1/offers/{offerId}/booking-link` | No | The booking link of a `REDIRECT` offer, looked up when it is asked for; a second request needs no provider call | 1 |
| GET | `/api/v1/flights/{flightId}/seats` | No | Seat map (SkyRoute Air only), routed directly to `skyroute-air` | 3 |
| POST | `/api/v1/bookings` | Yes | Creates a booking and holds every seat. Requires `Idempotency-Key` | 3 |
| GET | `/api/v1/bookings` | Yes | Current user's bookings, newest first; failed bookings are not listed | 3 |
| GET | `/api/v1/bookings/{bookingId}` | Yes | Booking details and status | 3 |
| POST | `/api/v1/bookings/{bookingId}/price-confirmation` | Yes | Accepts a price that changed when the seats were held; required before paying when `priceChanged` is true | 3 |
| POST | `/api/v1/bookings/{bookingId}/payment` | Yes | Pays for the booking with a test card. Requires `Idempotency-Key` | 3 |
| POST | `/api/v1/bookings/{bookingId}/cancel` | Yes | Cancels a held or confirmed booking (`409 /problems/payment-in-progress` while a payment runs) | 3 |
| DELETE | `/api/v1/me/personal-data` | Yes | Removes passenger names, birth dates and the contact email from the traveler's bookings (trim candidate) | 3 |
| GET / POST / DELETE | `/api/v1/price-alerts` | Yes | Price alerts | 4 |

"Book on..." uses the `bookingLink` of the offer when it has one. An offer with `bookingLinkOnRequest: true` gets it from the booking-link operation, which answers `{ "available": true, "bookingLink": "https://..." }` or `{ "available": false }` and makes at most one provider call for each offer, under the provider's quota.

### Example: search

```http
POST /api/v1/searches
Content-Type: application/json

{
  "origin": "BOG",
  "destination": "MAD",
  "departureDate": "2027-03-10",
  "returnDate": "2027-03-24",
  "passengers": { "adults": 1, "children": 0, "infants": 0 },
  "cabin": "ECONOMY",
  "currency": "USD"
}
```

```json
{
  "searchId": "srch_01JH8Z...",
  "status": "PARTIAL",
  "providers": [
    { "provider": "IGNAV", "status": "OK", "offers": 42, "fromCache": true, "latencyMs": 3 },
    { "provider": "SERPAPI", "status": "OK", "offers": 31, "fromCache": false, "latencyMs": 2140 },
    { "provider": "DUFFEL", "status": "OK", "offers": 12, "fromCache": false, "latencyMs": 1830 },
    { "provider": "SKYROUTE_AIR", "status": "TIMEOUT", "offers": 0, "fromCache": false, "latencyMs": 4000 }
  ],
  "offers": [
    {
      "offerId": "off_ignav_5e4fcd2f",
      "provider": "IGNAV",
      "itineraryKey": "9f2c41d7...",
      "price": { "amount": "1250.00", "currency": "USD" },
      "bookingType": "REDIRECT",
      "sandbox": false,
      "alsoAvailableAt": [ { "provider": "SERPAPI", "price": { "amount": "1279.00", "currency": "USD" } } ],
      "slices": [
        {
          "origin": "BOG", "destination": "MAD", "durationMinutes": 610, "stops": 0,
          "segments": [
            { "carrier": "IB", "flightNumber": "IB6588", "departure": "2027-03-10T15:35", "arrival": "2027-03-11T07:45", "aircraft": "Airbus A350" }
          ]
        }
      ],
      "baggage": { "carryOn": 1, "checked": 1 },
      "expiresAt": "2027-02-01T18:30:00Z"
    }
  ],
  "tags": { "best": "off_ignav_5e4fcd2f", "cheapest": "off_ignav_5e4fcd2f", "fastest": "off_duffel_..." }
}
```

The example shows the target system with four providers; the MVP has three (no Duffel).

- `status` is `COMPLETE` when every active provider responded, and `PARTIAL` when at least one failed or was skipped. Provider statuses: `OK`, `TIMEOUT`, `ERROR`, `CIRCUIT_OPEN`, `SKIPPED_QUOTA`.
- Each flight is one offer, at its cheapest price; `alsoAvailableAt` names every other site that sells it, once, with its lowest price. An offer that only one site has leaves the field out.
- Offers come best first. `tags` names the best, the cheapest and the fastest offer of the answer; all three may be the same one. Without offers there are no tags.
- `flightNumber` is the carrier code followed by the number, without a space.
- Provider `fromCache` is always present: `true` when the offers come from an equal search of the last 30 minutes.
- Converted prices carry `approximatePrice: true`; it is `false` when the price is the provider's own.
- `offerId` is opaque: clients send it back as it is and never read it. Offer details answer `410 /problems/offer-unavailable` when the search is no longer stored or was made for other passengers, and `404 /problems/not-found` for an ID this service did not issue.
- When no provider answers (and not all were skipped for quota), the answer is `503 /problems/no-provider-available`. When all were skipped for quota it is `200`, `PARTIAL`, with no offers.
- Validation: origin and destination are known IATA codes and differ; departure is not in the past nor more than 330 days ahead; return is not before departure; 1 to 9 passengers with at least 1 adult and no more infants than adults; cabin `ECONOMY`, `PREMIUM_ECONOMY`, `BUSINESS` or `FIRST`; currency `USD`, `EUR` or `COP`. Each invalid field is named in a `400 /problems/validation`.

### Example: create booking

```http
POST /api/v1/bookings
Authorization: Bearer <jwt>
Idempotency-Key: 6b1f2c9e-...

{
  "offerId": "off_skyroute_8812",
  "currency": "USD",
  "passengers": [
    { "type": "ADULT", "firstName": "Ana", "lastName": "Perez", "birthDate": "1995-05-02",
      "seats": [ { "flightId": "SR101-2027-03-10", "seat": "14A" } ] }
  ],
  "contactEmail": "ana@example.com"
}
```

- Each adult and child has one seat per flight of the offer; an infant has no seat and travels on an adult's lap (`lapOf`). Age bands are measured on the date of the last flight: adult 12 or older, child 2 to 11, infant under 2.
- No document number or phone is asked for.
- Response `201 Created`: `{ "bookingId": "bkg_...", "status": "SEAT_HELD", "holdExpiresAt": "...", "total": { ... }, "priceChanged": false }`. When the SkyRoute Air price changed since the search, `priceChanged` is true and the traveler confirms the new total before paying.
- If any seat is already taken, no seat is held: `409 Conflict` with `type: /problems/seat-unavailable` and `seats[]` naming them.
- The payment answer is the booking after the attempt: `CONFIRMED`; `SEAT_HELD` after a decline with the attempts left; `CANCELLED` (`PAYMENT_FAILED`) after the third decline; `PAYMENT_PENDING` after a timeout (retry with the same key); or `FAILED` (`TICKETING_FAILED`) with the payment refunded.

## Problem types

| Type | Status | Raised by | When |
| --- | --- | --- | --- |
| `/problems/validation` | 400 | All | A field is invalid; `errors[]` names each field |
| `/problems/idempotency-key-missing` | 400 | Bookings, payments | Mutation without `Idempotency-Key` |
| `/problems/idempotency-key-reused` | 422 | Bookings, payments | Same key, different body |
| `/problems/unauthorized` | 401 | Gateway | Missing or invalid JWT |
| `/problems/not-found` | 404 | All | Unknown ID, or another user's booking |
| `/problems/no-provider-available` | 503 | Search | No provider answered and not all were skipped for quota; for a booking link, the lookup failed |
| `/problems/provider-paused` | 503 | Search | A booking link was asked for and its provider reached a usage limit |
| `/problems/offer-unavailable` | 410 | Search, providers, bookings | The offer no longer exists at the provider, or its search is no longer stored |
| `/problems/payload-too-large` | 413 | Search | The body of a request is over 16 KB |
| `/problems/seat-unavailable` | 409 | Providers, bookings | A requested seat is taken; `seats[]` names them |
| `/problems/invalid-booking-state` | 409 | Bookings | The action is not allowed in the current state |
| `/problems/payment-in-progress` | 409 | Bookings | Cancel while `PAYMENT_PENDING` |
| `/problems/hold-expired` | 409 | Bookings | Pay after the hold expired |
| `/problems/provider-error` | 502 | Providers | The provider failed or answered badly |
| `/problems/upstream-timeout` | 504 | Gateway | The service behind the route did not answer within the route timeout |
| `/problems/service-unavailable` | 503 | Gateway, search | The service behind the route could not be reached or had no free connection; for offer details and booking links, the store does not answer |

Every Problem Details answer carries the request's `X-Correlation-Id`, and the gateway's own answers also carry the CORS headers, so the browser can read them.

## Headers

| Header | Set by | Rule |
| --- | --- | --- |
| `X-Correlation-Id` | Gateway when absent or invalid; every service forwards it on HTTP calls and in the event envelope | Lowercase UUID. A valid UUID in any case is kept as the same value, normalized to lowercase; anything else is replaced. Echoed in every response |
| `X-Search-Summary` | `search-service`, on the answer to a valid search, `200` or `503` | Internal: trip type and whether the stored sites came from the store, for example `ONE_WAY;LIVE`. The gateway reads it to measure the search and removes it, so the browser never sees it |
| `X-User-Id` | Gateway, from the JWT `sub` claim, on authenticated routes only | Services trust it only from the gateway network; any value sent by the browser is removed |
| `Authorization` | Browser | Validated by the gateway; services do not re-validate in the MVP |
| `Idempotency-Key` | Browser (bookings, payments); `booking-service` (calls to `payment-service`, and the booking ID towards `skyroute-air`) | Same key within 24 hours returns the same answer |

## Internal provider contract

Every adapter (`provider-*` and `skyroute-air`) exposes:

| Method | Path | Description |
| --- | --- | --- |
| POST | `/internal/v1/offers/search` | Receives the search request above and returns `{ provider, offers[] }` in the common model, each answer saying whether the call was real or served by WireMock. An error answer carries `realCall: true` when a request was sent to the real provider. Called by `search-service` with a budget of 12.3 s for Ignav and 4 s for the others, one retry included |
| POST | `/internal/v1/offers/booking-link` | For adapters whose offers have a `bookingToken` and no link: looks up the link of one offer with at most one provider call. Called by `search-service` with a budget of 6.3 s for Ignav |
| GET | `/internal/v1/offers/{providerOfferId}` | Re-checks price and availability; `410` when the offer is no longer sold. `search-service` calls it only for SkyRoute Air, with a budget of 4 s |
| POST | `/internal/v1/holds` | `DIRECT` providers only: holds every seat of a booking, all or nothing. Idempotent by booking ID |
| DELETE | `/internal/v1/holds/{holdId}` | Releases the hold (compensation). Idempotent; releasing a released or expired hold answers `204` |
| POST | `/internal/v1/holds/{holdId}/confirm` | Tickets the booking and returns the 6-character record locator (PNR). Idempotent |

Internal endpoints are not routed by the gateway; they are reachable only on the Compose network (or the VPC). The MVP has no provider health endpoint (provider status comes with each search answer and from metrics).

## Internal payment API (phase 3)

`payment-service` exposes `POST /internal/v1/payments` (authorize a simulated payment by test card; requires `Idempotency-Key`), `GET /internal/v1/payments/{paymentId}` (read a payment, used to settle a timed-out attempt) and `POST /internal/v1/payments/{paymentId}/refund` (mark it refunded; idempotent). Only `booking-service` calls it, with a 3 s timeout and one retry with the same key. The full card number and CVC are never stored, logged or traced: only the last four digits and the brand.

## Events (SNS to SQS)

Common envelope:

```json
{
  "eventId": "evt_...",
  "type": "booking.confirmed",
  "version": 1,
  "occurredAt": "2027-02-01T18:22:10Z",
  "correlationId": "c0ffee-...",
  "data": { }
}
```

| Event | Publisher | Consumers | `data` | Phase |
| --- | --- | --- | --- | --- |
| `booking.seat-held` | booking | notification | bookingId, userId, holdExpiresAt | 3 |
| `booking.confirmed` | booking | notification, price-alert | bookingId, userId, pnr, flightIds, total | 3 |
| `booking.cancelled` | booking | notification | bookingId, userId, reason | 3 |
| `booking.expired` | booking | notification | bookingId, userId | 3 |
| `payment.succeeded` | payment | booking | paymentId, bookingId, amount | 4 |
| `payment.failed` | payment | booking | paymentId, bookingId, reason | 4 |
| `price.dropped` | price-alert | notification | alertId, userId, route, previousPrice, newPrice | 4 |

- In phase 3 the booking events are written only through the transactional outbox of `booking-service` to one SNS topic, `skyroute-booking-events`, on LocalStack. No queue or consumer exists until phase 4. The booking events are described as AsyncAPI 3.0, and the JSON Schema files in `contracts/events/` are generated from it.
- `booking.seat-held` is published only on the first entry into `SEAT_HELD`; a declined payment that returns the booking to `SEAT_HELD` publishes nothing.
- No event carries passenger names, emails or birth dates; `userId` is the opaque identity-provider subject.
- From phase 4, consumers are **idempotent** (they store processed `eventId` values) and every queue has a **dead-letter queue** after 5 attempts.

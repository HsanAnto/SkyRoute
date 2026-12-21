# 04 - API contracts

The full contracts will live in `contracts/openapi/*.yaml` and `contracts/events/*.schema.json`. This document defines their first version.

Conventions: JSON, `camelCase`, ISO-8601 dates, money as `{ "amount": "1250.00", "currency": "USD" }` (amount as a string to avoid precision loss), errors as **RFC 9457 Problem Details**, version in the path (`/api/v1`).

## Public API (through `api-gateway`)

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| GET | `/api/v1/airports?query=bog` | No | Airport autocomplete |
| POST | `/api/v1/searches` | No | Runs a search and returns unified offers |
| GET | `/api/v1/offers/{offerId}` | No | Offer details (re-validates the price with the provider) |
| POST | `/api/v1/offers/{offerId}/booking-link` | No | Checkout link for `REDIRECT` offers |
| GET | `/api/v1/flights/{flightId}/seats` | No | Seat map (SkyRoute Air only) |
| POST | `/api/v1/bookings` | Yes | Creates a booking and holds the seat. Requires `Idempotency-Key` |
| GET | `/api/v1/bookings` | Yes | Current user's bookings |
| GET | `/api/v1/bookings/{bookingId}` | Yes | Booking details and status |
| POST | `/api/v1/bookings/{bookingId}/payment` | Yes | Pays for the booking. Requires `Idempotency-Key` |
| POST | `/api/v1/bookings/{bookingId}/cancel` | Yes | Cancels the booking |
| GET / POST / DELETE | `/api/v1/price-alerts` | Yes | Price alerts (phase 4) |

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
    { "provider": "SERPAPI", "status": "SKIPPED_QUOTA", "offers": 0 },
    { "provider": "DUFFEL", "status": "OK", "offers": 12, "fromCache": false, "latencyMs": 1830 },
    { "provider": "SKYROUTE_AIR", "status": "TIMEOUT", "offers": 0, "latencyMs": 3000 }
  ],
  "offers": [
    {
      "offerId": "off_ignav_5e4fcd2f",
      "itineraryKey": "IB6588-2027-03-10|IB6587-2027-03-24",
      "price": { "amount": "1250.00", "currency": "USD" },
      "bookingType": "REDIRECT",
      "sandbox": false,
      "alsoAvailableAt": [ { "provider": "SERPAPI", "price": { "amount": "1279.00", "currency": "USD" } } ],
      "slices": [
        {
          "origin": "BOG", "destination": "MAD", "durationMinutes": 610, "stops": 0,
          "segments": [
            { "carrier": "IB", "flightNumber": "6588", "departure": "2027-03-10T15:35", "arrival": "2027-03-11T07:45", "aircraft": "Airbus A350" }
          ]
        }
      ],
      "baggage": { "carryOn": 1, "checked": 1 },
      "expiresAt": "2027-02-01T18:30:00Z"
    }
  ],
  "tags": { "cheapest": "off_ignav_5e4fcd2f", "fastest": "off_duffel_..." }
}
```

`status` is `COMPLETE` when every active provider responded, and `PARTIAL` when at least one failed or was skipped.

### Example: create booking

```http
POST /api/v1/bookings
Authorization: Bearer <jwt>
Idempotency-Key: 6b1f2c9e-...

{
  "offerId": "off_skyroute_8812",
  "passengers": [
    { "type": "ADULT", "firstName": "Ana", "lastName": "Perez", "birthDate": "1995-05-02", "documentNumber": "X1234567", "seat": "14A" }
  ],
  "contact": { "email": "ana@example.com", "phone": "+57 300 000 0000" }
}
```

Response `201 Created`: `{ "bookingId": "bkg_...", "status": "SEAT_HELD", "holdExpiresAt": "...", "total": { ... } }`.
If the seat is already taken: `409 Conflict` with `type: /problems/seat-unavailable`.

## Internal provider contract

Every adapter (`provider-*` and `skyroute-air`) exposes:

| Method | Path | Description |
| --- | --- | --- |
| POST | `/internal/v1/offers/search` | Receives the search request above and returns `{ provider, offers[] }` in the common model |
| GET | `/internal/v1/offers/{providerOfferId}` | Re-validates price and availability |
| POST | `/internal/v1/offers/{providerOfferId}/booking-link` | `REDIRECT` providers only |
| POST | `/internal/v1/holds` | `DIRECT` providers only: holds seats or the offer. Idempotent |
| DELETE | `/internal/v1/holds/{holdId}` | Releases the hold (compensation) |
| POST | `/internal/v1/holds/{holdId}/confirm` | Tickets the booking and returns the record locator (PNR) |
| GET | `/internal/v1/health/provider` | External provider status and remaining quota |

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

| Event | Publisher | Consumers | `data` |
| --- | --- | --- | --- |
| `booking.seat-held` | booking | notification | bookingId, userId, holdExpiresAt |
| `booking.confirmed` | booking | notification, price-alert | bookingId, userId, pnr, itinerary, total |
| `booking.cancelled` | booking | notification | bookingId, userId, reason |
| `booking.expired` | booking | notification | bookingId, userId |
| `payment.succeeded` | payment | booking | paymentId, bookingId, amount |
| `payment.failed` | payment | booking | paymentId, bookingId, reason |
| `price.dropped` | price-alert | notification | alertId, userId, route, previousPrice, newPrice |

Consumers are **idempotent** (they store processed `eventId` values) and every queue has a **dead-letter queue** after 5 attempts.

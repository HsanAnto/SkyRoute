# Contract Summary - SkyRoute MVP

Upstream inputs: `inception/units-generation/unit-of-work.md` (U1 to U12) and `unit-of-work-dependency.md` (edges and integration points), `inception/domain-design/components.md` (entity shapes) and `decisions.md` (ADR-001 to ADR-006), `inception/requirements-analysis/requirements.md` (FR and NFR IDs), `inception/user-stories/stories.md` (defaults D1 to D8), `docs/04-api-contracts.md` (first version), `docs/02-architecture.md` (timeouts and retries). Answers: `contract-design-questions.md` Q1 to Q4 and the confirmed summary.

These specs are the content each Unit writes first into `contracts/` (project rule): `contracts/openapi/*.yaml` and `contracts/events/*.schema.json` (`docs/04`). Shared conventions, not repeated in every block: JSON in `camelCase`; ISO-8601 dates (`2027-03-10`) and instants (`2027-03-10T15:35:00Z`); local flight times as `2027-03-10T15:35` without offset (airport local time); money as `{ "amount": "1250.00", "currency": "USD" }` with the amount a decimal string; every error is RFC 9457 Problem Details with media type `application/problem+json`; every request and response carries `X-Correlation-Id`.

## Contracts

| # | Provider Unit | Consumer | Mechanism | Owner |
| --- | --- | --- | --- | --- |
| C1 | U2 u2-search-service (U7 fills phase-2 fields) | U4, U8, U12 (WebApp); External: public web | Sync REST, OpenAPI, public | U2 |
| C2 | U2 defines; U3, U5, U6, U9 implement | U2, U7 (SearchService); U11 (BookingService) | Sync REST, OpenAPI, internal | U2 |
| C3 | U9 u9-skyroute-air-inventory | U12 (WebApp); External: public web | Sync REST, OpenAPI, public | U9 |
| C4 | U11 u11-booking-service | U12 (WebApp); External: public web | Sync REST, OpenAPI, JWT | U11 |
| C5 | U10 u10-payment-service | U11 (BookingService) | Sync REST, OpenAPI, internal | U10 |
| C6 | U11 u11-booking-service | None in the MVP (phase 4 notification and price alerts) | Async events, SNS, AsyncAPI | U11 |
| C7 | U2 u2-search-service | U2, U7 (SearchService); U11 (BookingService) | Shared read-only configuration file | U2 |
| C8 | U1 u1-walking-skeleton (gateway) | Every service | HTTP headers | U1 |

## Problem types

| Type | Status | Raised by | When |
| --- | --- | --- | --- |
| `/problems/validation` | 400 | All | A field is invalid; `errors[]` names each field |
| `/problems/idempotency-key-missing` | 400 | C4, C5 | Mutation without `Idempotency-Key` |
| `/problems/idempotency-key-reused` | 422 | C4, C5 | Same key, different body (FR11.2) |
| `/problems/unauthorized` | 401 | Gateway | Missing or invalid JWT (FR9.2) |
| `/problems/not-found` | 404 | All | Unknown ID, or another user's booking (FR9.3) |
| `/problems/no-provider-available` | 503 | C1 | No provider answered and not all were skipped for quota (FR3.4) |
| `/problems/offer-unavailable` | 410 | C1, C2, C4 | The offer no longer exists at the provider |
| `/problems/seat-unavailable` | 409 | C2, C4 | A requested seat is taken; `seats[]` names them (FR10.3) |
| `/problems/invalid-booking-state` | 409 | C4 | The action is not allowed in the current state |
| `/problems/payment-in-progress` | 409 | C4 | Cancel while `PAYMENT_PENDING` (Q3) |
| `/problems/hold-expired` | 409 | C4 | Pay after the hold expired |
| `/problems/provider-error` | 502 | C2 | The provider failed or answered badly |

---

## C1. Public search API

```yaml
openapi: 3.1.0
info: { title: SkyRoute public search API, version: 1.0.0 }
servers: [ { url: /api/v1 } ]
paths:
  /airports:
    get:
      summary: Airport suggestions (FR2.1)
      parameters:
        - { name: query, in: query, required: true, schema: { type: string, minLength: 2, maxLength: 60 } }
      responses:
        '200':
          content:
            application/json:
              schema: { type: array, maxItems: 10, items: { $ref: '#/components/schemas/Airport' } }
        '400': { $ref: '#/components/responses/Problem' }
  /searches:
    post:
      summary: Run a search across active providers (FR3.1 to FR3.7, D1, D4)
      requestBody:
        required: true
        content: { application/json: { schema: { $ref: '#/components/schemas/SearchRequest' } } }
      responses:
        '200':
          description: COMPLETE or PARTIAL; PARTIAL with no offers when every provider was skipped for quota (D4)
          content: { application/json: { schema: { $ref: '#/components/schemas/SearchResult' } } }
        '400': { $ref: '#/components/responses/Problem' }
        '503': { $ref: '#/components/responses/Problem' }
  /offers/{offerId}:
    get:
      summary: Offer details with a fresh price from the owning provider (Q1)
      parameters:
        - { name: offerId, in: path, required: true, schema: { type: string } }
        - { name: currency, in: query, required: true, schema: { $ref: '#/components/schemas/Currency' } }
        - { name: adults, in: query, required: true, schema: { type: integer, minimum: 1, maximum: 9 } }
        - { name: children, in: query, schema: { type: integer, minimum: 0, maximum: 8, default: 0 } }
        - { name: infants, in: query, schema: { type: integer, minimum: 0, maximum: 4, default: 0 } }
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Offer' } } } }
        '404': { $ref: '#/components/responses/Problem' }
        '410': { $ref: '#/components/responses/Problem' }
components:
  responses:
    Problem:
      description: RFC 9457 Problem Details
      content: { application/problem+json: { schema: { $ref: '#/components/schemas/Problem' } } }
  schemas:
    Currency: { type: string, enum: [USD, EUR, COP] }
    Money:
      type: object
      required: [amount, currency]
      properties:
        amount: { type: string, pattern: '^-?[0-9]+(\.[0-9]{1,2})?$' }
        currency: { type: string, pattern: '^[A-Z]{3}$' }
    Problem:
      type: object
      required: [type, title, status]
      properties:
        type: { type: string }
        title: { type: string }
        status: { type: integer }
        detail: { type: string }
        instance: { type: string }
        correlationId: { type: string }
        errors:
          type: array
          items: { type: object, properties: { field: { type: string }, message: { type: string } } }
    Airport:
      type: object
      required: [iataCode, name, city, country]
      properties:
        iataCode: { type: string, pattern: '^[A-Z]{3}$' }
        name: { type: string }
        city: { type: string }
        country: { type: string }
    Passengers:
      type: object
      required: [adults]
      description: 1 to 9 in total, at least 1 adult, infants no more than adults (FR3.7)
      properties:
        adults: { type: integer, minimum: 1, maximum: 9 }
        children: { type: integer, minimum: 0, maximum: 8, default: 0 }
        infants: { type: integer, minimum: 0, maximum: 4, default: 0 }
    SearchRequest:
      type: object
      required: [origin, destination, departureDate, passengers, cabin, currency]
      properties:
        origin: { type: string, pattern: '^[A-Z]{3}$' }
        destination: { type: string, pattern: '^[A-Z]{3}$' }
        departureDate: { type: string, format: date, description: today to 330 days ahead }
        returnDate: { type: string, format: date, description: absent for one way; on or after departureDate }
        passengers: { $ref: '#/components/schemas/Passengers' }
        cabin: { type: string, enum: [ECONOMY, PREMIUM_ECONOMY, BUSINESS, FIRST] }
        currency: { $ref: '#/components/schemas/Currency' }
    ProviderStatus:
      type: object
      required: [provider, status, offers]
      properties:
        provider: { type: string, enum: [IGNAV, SERPAPI, SKYROUTE_AIR] }
        status: { type: string, enum: [OK, ERROR, TIMEOUT, CIRCUIT_OPEN, SKIPPED_QUOTA] }
        offers: { type: integer, minimum: 0 }
        fromCache: { type: boolean, description: phase 2 field, optional }
        latencyMs: { type: integer, minimum: 0 }
    SearchResult:
      type: object
      required: [searchId, status, providers, offers]
      properties:
        searchId: { type: string }
        status: { type: string, enum: [COMPLETE, PARTIAL] }
        providers: { type: array, items: { $ref: '#/components/schemas/ProviderStatus' } }
        offers:
          type: array
          description: Ordered deterministically (FR5.4); default order by price in phase 1, by best score in phase 2 when kept
          items: { $ref: '#/components/schemas/Offer' }
        tags:
          type: object
          description: phase 2 field, optional (FR5.2, FR5.3)
          properties:
            cheapest: { type: string }
            fastest: { type: string }
            best: { type: string }
    Segment:
      type: object
      required: [carrier, flightNumber, origin, destination, departure, arrival]
      properties:
        carrier: { type: string }
        carrierName: { type: string }
        flightNumber: { type: string }
        origin: { type: string }
        destination: { type: string }
        departure: { type: string, description: airport local time, e.g. 2027-03-10T15:35 }
        arrival: { type: string }
        aircraft: { type: string }
        flightId: { type: string, description: SkyRoute Air only; used for the seat map (C3) }
    Slice:
      type: object
      required: [origin, destination, durationMinutes, stops, segments]
      properties:
        origin: { type: string }
        destination: { type: string }
        durationMinutes: { type: integer }
        stops: { type: integer, minimum: 0 }
        segments: { type: array, items: { $ref: '#/components/schemas/Segment' } }
    Offer:
      type: object
      required: [offerId, provider, itineraryKey, price, bookingType, slices]
      properties:
        offerId: { type: string, description: opaque; encodes provider and providerOfferId }
        provider: { type: string, enum: [IGNAV, SERPAPI, SKYROUTE_AIR] }
        itineraryKey: { type: string, description: fingerprint of carrier, flight number and departure of every segment (FR5.1) }
        price: { $ref: '#/components/schemas/Money' }
        approximate: { type: boolean, description: true when converted with the fixed rates (FR3.6) }
        bookingType: { type: string, enum: [REDIRECT, DIRECT] }
        bookingLink: { type: string, format: uri, description: REDIRECT offers only; absent means "Link unavailable" (FR4.6) }
        alsoAvailableAt:
          type: array
          description: phase 2 field, optional (FR6.7)
          items:
            type: object
            required: [provider, price]
            properties:
              provider: { type: string }
              price: { $ref: '#/components/schemas/Money' }
              approximate: { type: boolean }
              bookingLink: { type: string, format: uri }
        slices: { type: array, minItems: 1, maxItems: 2, items: { $ref: '#/components/schemas/Slice' } }
        baggage:
          type: object
          properties: { carryOn: { type: integer }, checked: { type: integer } }
        bookableForPassengers: { type: integer, description: present only if the FR10.5 trim is applied (1) }
```

Notes: the result holds every offer of the search; the frontend shows 20 at a time (D8). `sandbox` from `docs/04` is not part of the MVP (Duffel is phase 4).

## C2. Internal provider contract

Implemented by every adapter and by SkyRoute Air (ADR 0002). Search operations are implemented by U3, U5 and U6; hold, release and ticket only by SkyRoute Air (U9), the only `DIRECT` provider in the MVP. Not routed by the gateway.

```yaml
openapi: 3.1.0
info: { title: SkyRoute internal provider contract, version: 1.0.0 }
servers: [ { url: /internal/v1 } ]
paths:
  /offers/search:
    post:
      summary: Search this provider (called by SearchService with a budget of 12.3 s for Ignav)
      requestBody:
        content: { application/json: { schema: { $ref: '#/components/schemas/ProviderSearchRequest' } } }
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/ProviderSearchResult' } } } }
        '400': { description: Problem Details, request not supported by this provider }
        '502': { description: Problem Details, /problems/provider-error }
  /offers/{providerOfferId}:
    get:
      summary: Re-check price and availability (C1 GET /offers)
      parameters:
        - { name: providerOfferId, in: path, required: true, schema: { type: string } }
        - { name: adults, in: query, required: true, schema: { type: integer } }
        - { name: children, in: query, schema: { type: integer } }
        - { name: infants, in: query, schema: { type: integer } }
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/ProviderOffer' } } } }
        '410': { description: Problem Details, /problems/offer-unavailable }
  /holds:
    post:
      summary: Hold every seat of a booking, all or nothing (DIRECT only; FR10.3, ADR-003)
      parameters:
        - { name: Idempotency-Key, in: header, required: true, description: the booking ID, schema: { type: string } }
      requestBody:
        content: { application/json: { schema: { $ref: '#/components/schemas/HoldRequest' } } }
      responses:
        '201': { content: { application/json: { schema: { $ref: '#/components/schemas/Hold' } } } }
        '200': { description: repeat of the same key, same Hold }
        '409': { description: Problem Details /problems/seat-unavailable with seats[] }
        '410': { description: Problem Details /problems/offer-unavailable }
  /holds/{holdRef}:
    delete:
      summary: Release the hold (compensation). Idempotent; releasing a released or expired hold answers 204
      parameters:
        - { name: holdRef, in: path, required: true, schema: { type: string } }
      responses:
        '204': { description: released }
  /holds/{holdRef}/confirm:
    post:
      summary: Ticket the held seats and issue a PNR (FR11.4). Idempotent by holdRef
      parameters:
        - { name: holdRef, in: path, required: true, schema: { type: string } }
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Ticket' } } } }
        '409': { description: Problem Details /problems/hold-expired when heldUntil has passed }
        '502': { description: Problem Details /problems/provider-error }
components:
  schemas:
    Money:
      type: object
      required: [amount, currency]
      properties: { amount: { type: string }, currency: { type: string } }
    ProviderSearchRequest:
      type: object
      required: [origin, destination, departureDate, passengers, cabin]
      properties:
        origin: { type: string }
        destination: { type: string }
        departureDate: { type: string, format: date }
        returnDate: { type: string, format: date }
        passengers:
          type: object
          properties: { adults: { type: integer }, children: { type: integer }, infants: { type: integer } }
        cabin: { type: string }
        preferredCurrency: { type: string, description: a hint; the provider may answer in its own currency }
    ProviderOffer:
      type: object
      required: [providerOfferId, price, bookingType, slices]
      properties:
        providerOfferId: { type: string }
        price: { $ref: '#/components/schemas/Money' }
        bookingType: { type: string, enum: [REDIRECT, DIRECT] }
        bookingLink: { type: string, format: uri }
        slices: { type: array, description: same Slice shape as C1 }
        baggage: { type: object }
    ProviderSearchResult:
      type: object
      required: [provider, realCall, offers]
      properties:
        provider: { type: string, enum: [IGNAV, SERPAPI, SKYROUTE_AIR] }
        realCall: { type: boolean, description: true only for a real call to the external API; SearchService counts quota from it (ADR-002) }
        offers: { type: array, items: { $ref: '#/components/schemas/ProviderOffer' } }
    HoldRequest:
      type: object
      required: [providerOfferId, seats, passengers]
      properties:
        providerOfferId: { type: string }
        seats:
          type: array
          minItems: 1
          description: one entry per seated passenger per flight
          items:
            type: object
            required: [flightId, seat]
            properties: { flightId: { type: string }, seat: { type: string, pattern: '^[0-9]{1,2}[A-K]$' } }
        passengers:
          type: object
          description: counts only; no names reach the airline before ticketing
          properties: { adults: { type: integer }, children: { type: integer }, infants: { type: integer } }
    Hold:
      type: object
      required: [holdRef, heldUntil, price]
      properties:
        holdRef: { type: string, description: equals the booking ID (ADR-006) }
        heldUntil: { type: string, format: date-time, description: hold time plus 10 min 30 s (ADR-003) }
        price:
          type: object
          required: [fare, seats, total]
          properties:
            fare: { $ref: '#/components/schemas/Money' }
            seats: { $ref: '#/components/schemas/Money' }
            total: { $ref: '#/components/schemas/Money' }
    Ticket:
      type: object
      required: [pnr, issuedAt]
      properties:
        pnr: { type: string, pattern: '^[A-Z0-9]{6}$' }
        issuedAt: { type: string, format: date-time }
```

Error kinds an adapter maps provider failures to: `400` (request not supported, for example an unknown airport for that provider), `502 /problems/provider-error`. A timeout is decided by the caller, not reported by the adapter. The `GET /internal/v1/health/provider` operation in `docs/04` is not part of the MVP: quota state lives in SearchService (ADR-002).

## C3. Public seat map

Routed by the gateway to SkyRoute Air, GET only, no authentication (ADR-004).

```yaml
openapi: 3.1.0
info: { title: SkyRoute public seat map, version: 1.0.0 }
servers: [ { url: /api/v1 } ]
paths:
  /flights/{flightId}/seats:
    get:
      summary: Seat map of one SkyRoute Air flight (FR10.1, FR8.2)
      parameters:
        - { name: flightId, in: path, required: true, schema: { type: string } }
      responses:
        '200':
          content:
            application/json:
              schema:
                type: object
                required: [flightId, aircraftType, rows, seatTypes]
                properties:
                  flightId: { type: string }
                  aircraftType: { type: string }
                  columns: { type: array, items: { type: string }, description: e.g. [A, B, C, AISLE, D, E, F] }
                  seatTypes:
                    type: array
                    items:
                      type: object
                      required: [type, surcharge]
                      properties:
                        type: { type: string, enum: [WINDOW, MIDDLE, AISLE, EXIT_ROW] }
                        surcharge: { type: object, description: Money in USD }
                  rows:
                    type: array
                    items:
                      type: object
                      required: [row, seats]
                      properties:
                        row: { type: integer }
                        exitRow: { type: boolean }
                        seats:
                          type: array
                          items:
                            type: object
                            required: [seat, type, status]
                            properties:
                              seat: { type: string, example: 14C }
                              type: { type: string, enum: [WINDOW, MIDDLE, AISLE, EXIT_ROW] }
                              status: { type: string, enum: [FREE, TAKEN, NOT_AVAILABLE], description: a held seat whose heldUntil passed is FREE }
        '404': { description: Problem Details /problems/not-found }
```

The seat map never reveals who holds a seat or until when.

## C4. Public booking API

All operations require a valid JWT (the gateway answers `401` otherwise; FR9.2). Another user's booking answers `404` (FR9.3).

```yaml
openapi: 3.1.0
info: { title: SkyRoute public booking API, version: 1.0.0 }
servers: [ { url: /api/v1 } ]
security: [ { bearer: [] } ]
paths:
  /bookings:
    post:
      summary: Create a booking and hold every seat (FR10.2, FR10.3, FR11.1, D6)
      parameters: [ { $ref: '#/components/parameters/IdempotencyKey' } ]
      requestBody:
        content: { application/json: { schema: { $ref: '#/components/schemas/CreateBooking' } } }
      responses:
        '201': { content: { application/json: { schema: { $ref: '#/components/schemas/Booking' } } } }
        '200': { description: repeat of the same key within 24 h, same body as the first answer }
        '400': { description: validation (including age bands D3) or missing key }
        '409': { description: /problems/seat-unavailable with seats[]; the booking is FAILED }
        '410': { description: /problems/offer-unavailable }
        '422': { description: /problems/idempotency-key-reused }
    get:
      summary: The signed-in traveler's bookings, newest first; FAILED bookings are not listed (FR15.1)
      responses:
        '200':
          content:
            application/json:
              schema: { type: array, items: { $ref: '#/components/schemas/BookingSummary' } }
  /bookings/{bookingId}:
    get:
      summary: Booking details and state
      parameters: [ { $ref: '#/components/parameters/BookingId' } ]
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Booking' } } } }
        '404': { description: /problems/not-found }
  /bookings/{bookingId}/price-confirmation:
    post:
      summary: Accept a price that changed at hold time (D6); required before paying when priceChanged is true
      parameters: [ { $ref: '#/components/parameters/BookingId' } ]
      requestBody:
        content: { application/json: { schema: { type: object, required: [total], properties: { total: { $ref: '#/components/schemas/Money' } } } } }
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Booking' } } } }
        '409': { description: /problems/invalid-booking-state, or the total no longer matches }
  /bookings/{bookingId}/payment:
    post:
      summary: Pay with a test card (FR11.1, FR12.1 to FR12.3, Q4)
      parameters: [ { $ref: '#/components/parameters/BookingId' }, { $ref: '#/components/parameters/IdempotencyKey' } ]
      requestBody:
        content: { application/json: { schema: { $ref: '#/components/schemas/PaymentRequest' } } }
      responses:
        '200':
          description: >
            The booking after the attempt: CONFIRMED (approved and ticketed), SEAT_HELD with
            lastPaymentOutcome DECLINED and declinedAttemptsLeft, CANCELLED with reason
            PAYMENT_FAILED after the third decline, PAYMENT_PENDING with lastPaymentOutcome
            TIMEOUT (retry with the same key), or FAILED with reason TICKETING_FAILED and the
            payment refunded (Q4)
          content: { application/json: { schema: { $ref: '#/components/schemas/Booking' } } }
        '400': { description: validation or missing key }
        '409': { description: /problems/hold-expired or /problems/invalid-booking-state }
        '422': { description: /problems/idempotency-key-reused }
  /bookings/{bookingId}/cancel:
    post:
      summary: Cancel a held or confirmed booking (FR15.2, FR12.6)
      parameters: [ { $ref: '#/components/parameters/BookingId' } ]
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Booking' } } } }
        '409': { description: /problems/payment-in-progress (Q3) or /problems/invalid-booking-state (already cancelled, expired or failed) }
  /me/personal-data:
    delete:
      summary: Remove passenger names, birth dates and contact email from the traveler's bookings (FR15.3, Could)
      responses:
        '204': { description: deleted }
components:
  securitySchemes:
    bearer: { type: http, scheme: bearer, bearerFormat: JWT }
  parameters:
    IdempotencyKey: { name: Idempotency-Key, in: header, required: true, schema: { type: string, minLength: 8, maxLength: 64 } }
    BookingId: { name: bookingId, in: path, required: true, schema: { type: string } }
  schemas:
    Money:
      type: object
      required: [amount, currency]
      properties: { amount: { type: string }, currency: { type: string } }
    Passenger:
      type: object
      required: [type, firstName, lastName, birthDate]
      properties:
        type: { type: string, enum: [ADULT, CHILD, INFANT] }
        firstName: { type: string, minLength: 1, maxLength: 60 }
        lastName: { type: string, minLength: 1, maxLength: 60 }
        birthDate: { type: string, format: date, description: age band checked on the last flight date (D3) }
        seats:
          type: array
          description: one per flight for ADULT and CHILD; empty for INFANT
          items:
            type: object
            required: [flightId, seat]
            properties: { flightId: { type: string }, seat: { type: string } }
        lapOf: { type: integer, description: INFANT only; index of the adult in passengers }
    CreateBooking:
      type: object
      required: [offerId, currency, passengers, contactEmail]
      properties:
        offerId: { type: string }
        currency: { type: string, enum: [USD, EUR, COP] }
        passengers: { type: array, minItems: 1, maxItems: 9, items: { $ref: '#/components/schemas/Passenger' } }
        contactEmail: { type: string, format: email }
    PaymentRequest:
      type: object
      required: [cardNumber, expiry, cvc]
      properties:
        cardNumber: { type: string, pattern: '^[0-9 ]{12,23}$' }
        expiry: { type: string, pattern: '^(0[1-9]|1[0-2])/[0-9]{2}$' }
        cvc: { type: string, pattern: '^[0-9]{3,4}$' }
    Booking:
      type: object
      required: [bookingId, status, total, flights, passengers]
      properties:
        bookingId: { type: string }
        status: { type: string, enum: [CREATED, SEAT_HELD, PAYMENT_PENDING, CONFIRMED, CANCELLED, EXPIRED, FAILED] }
        reason: { type: string, enum: [PAYMENT_FAILED, TICKETING_FAILED, SEATS_UNAVAILABLE, PROVIDER_ERROR, BY_TRAVELER] }
        holdExpiresAt: { type: string, format: date-time }
        priceChanged: { type: boolean }
        previousTotal: { $ref: '#/components/schemas/Money' }
        total: { $ref: '#/components/schemas/Money' }
        totalApproximate: { type: boolean }
        lastPaymentOutcome: { type: string, enum: [APPROVED, DECLINED, NOT_TEST_CARD, TIMEOUT] }
        declinedAttemptsLeft: { type: integer, minimum: 0, maximum: 3 }
        payment:
          type: object
          properties:
            cardLast4: { type: string }
            cardBrand: { type: string }
            amount: { $ref: '#/components/schemas/Money' }
            refunded: { type: boolean }
        pnr: { type: string }
        flights: { type: array, items: { type: object, description: flightId, flightNumber, origin, destination, departure, arrival } }
        passengers: { type: array, items: { $ref: '#/components/schemas/Passenger' } }
        personalDataDeleted: { type: boolean }
    BookingSummary:
      type: object
      required: [bookingId, status, route, departureDate]
      properties:
        bookingId: { type: string }
        pnr: { type: string }
        status: { type: string }
        reason: { type: string }
        route: { type: string, example: BOG-MAD }
        departureDate: { type: string, format: date }
        paymentInProgress: { type: boolean }
```

Notes: the card number and CVC are sent once to C4, passed to C5 and never stored or logged by BookingService (FR12.4). "Not a test card" counts as a decline (AC4.5.5). An attempt after which the booking is still `SEAT_HELD` publishes no event (D5).

## C5. Internal payment API

```yaml
openapi: 3.1.0
info: { title: SkyRoute internal payment API, version: 1.0.0 }
servers: [ { url: /internal/v1 } ]
paths:
  /payments:
    post:
      summary: Authorize a simulated payment by test card (FR12.1). BookingService calls it with a 3 s timeout and one retry with the same key
      parameters:
        - { name: Idempotency-Key, in: header, required: true, schema: { type: string } }
      requestBody:
        content:
          application/json:
            schema:
              type: object
              required: [bookingId, amount, cardNumber, expiry, cvc]
              properties:
                bookingId: { type: string }
                amount: { type: object, description: Money }
                cardNumber: { type: string }
                expiry: { type: string }
                cvc: { type: string }
      responses:
        '201': { content: { application/json: { schema: { $ref: '#/components/schemas/Payment' } } } }
        '200': { description: repeat of the same key, same Payment }
        '422': { description: /problems/idempotency-key-reused }
  /payments/{paymentId}:
    get:
      summary: Read a payment; used to settle a timed-out attempt
      parameters: [ { name: paymentId, in: path, required: true, schema: { type: string } } ]
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Payment' } } } }
  /payments/{paymentId}/refund:
    post:
      summary: Mark a payment refunded (FR12.6, Q4). Idempotent; refunding twice changes nothing
      parameters: [ { name: paymentId, in: path, required: true, schema: { type: string } } ]
      responses:
        '200': { content: { application/json: { schema: { $ref: '#/components/schemas/Payment' } } } }
        '409': { description: /problems/invalid-booking-state when the payment was not approved }
components:
  schemas:
    Payment:
      type: object
      required: [paymentId, bookingId, status, amount, cardLast4, cardBrand]
      properties:
        paymentId: { type: string }
        bookingId: { type: string }
        status: { type: string, enum: [APPROVED, DECLINED, NOT_TEST_CARD, REFUNDED] }
        declineReason: { type: string, enum: [INSUFFICIENT_FUNDS, NOT_TEST_CARD] }
        amount: { type: object, description: Money }
        cardLast4: { type: string, pattern: '^[0-9]{4}$' }
        cardBrand: { type: string }
        createdAt: { type: string, format: date-time }
        refundedAt: { type: string, format: date-time }
```

The timeout test card `4000 0000 0000 9995` makes PaymentService wait longer than the caller's 3 s timeout before answering `APPROVED`; BookingService then keeps `PAYMENT_PENDING` and settles it by repeating the request with the same key (C4 "Try again") or reading the payment.

## C6. Booking events

```yaml
asyncapi: 3.0.0
info: { title: SkyRoute booking events, version: 1.0.0 }
channels:
  bookingEvents:
    address: skyroute-booking-events
    description: SNS topic on LocalStack; written only through BookingService's transactional outbox (FR13.1, FR13.2)
    messages:
      seatHeld: { $ref: '#/components/messages/seatHeld' }
      confirmed: { $ref: '#/components/messages/confirmed' }
      cancelled: { $ref: '#/components/messages/cancelled' }
      expired: { $ref: '#/components/messages/expired' }
operations:
  publishBookingEvent:
    action: send
    channel: { $ref: '#/channels/bookingEvents' }
components:
  schemas:
    Envelope:
      type: object
      required: [eventId, type, version, occurredAt, correlationId, data]
      properties:
        eventId: { type: string, description: consumers deduplicate on it }
        type: { type: string }
        version: { type: integer, const: 1 }
        occurredAt: { type: string, format: date-time }
        correlationId: { type: string }
        data: { type: object }
  messages:
    seatHeld:
      name: booking.seat-held
      summary: First entry into SEAT_HELD only (D5)
      payload:
        allOf:
          - $ref: '#/components/schemas/Envelope'
          - properties: { data: { required: [bookingId, userId, holdExpiresAt], properties: { bookingId: { type: string }, userId: { type: string }, holdExpiresAt: { type: string, format: date-time } } } }
    confirmed:
      name: booking.confirmed
      payload:
        allOf:
          - $ref: '#/components/schemas/Envelope'
          - properties: { data: { required: [bookingId, userId, pnr, flightIds, total], properties: { bookingId: { type: string }, userId: { type: string }, pnr: { type: string }, flightIds: { type: array, items: { type: string } }, total: { type: object } } } }
    cancelled:
      name: booking.cancelled
      payload:
        allOf:
          - $ref: '#/components/schemas/Envelope'
          - properties: { data: { required: [bookingId, userId, reason], properties: { bookingId: { type: string }, userId: { type: string }, reason: { type: string } } } }
    expired:
      name: booking.expired
      payload:
        allOf:
          - $ref: '#/components/schemas/Envelope'
          - properties: { data: { required: [bookingId, userId], properties: { bookingId: { type: string }, userId: { type: string } } } }
```

No event carries passenger names, emails or birth dates (FR13.3, NFR15); `userId` is the opaque Keycloak subject. The JSON Schema files in `contracts/events/` are generated from these payloads.

## C7. Exchange-rate configuration (shared schema)

```yaml
# contracts/config/exchange-rates.schema.yaml - schema of the mounted file infra/config/exchange-rates.yaml
type: object
required: [version, base, rates]
properties:
  version: { type: string, description: date the rates were set, e.g. 2027-01-01 }
  base: { type: string, const: USD }
  rates:
    type: object
    required: [USD, EUR, COP]
    additionalProperties: false
    properties:
      USD: { type: string, const: '1' }
      EUR: { type: string, pattern: '^[0-9]+(\.[0-9]+)?$', description: units of EUR per 1 USD }
      COP: { type: string, pattern: '^[0-9]+(\.[0-9]+)?$', description: units of COP per 1 USD }
```

Rates are decimal strings, read into `BigDecimal`; results are rounded half-even to the currency's minor unit (USD and EUR 2 decimals, COP 0). The file is mounted read-only into both services (ADR-005).

## C8. Gateway headers

| Header | Set by | Rule |
| --- | --- | --- |
| `X-Correlation-Id` | Gateway when absent; every service forwards it on HTTP calls and in the event envelope | UUID; echoed in every response and Problem Details (FR16.1) |
| `X-User-Id` | Gateway, from the JWT `sub` claim, on authenticated routes only | Services trust it only from the gateway network; any value sent by the browser is removed by the gateway |
| `Authorization` | Browser | Validated by the gateway; services do not re-validate in the MVP |

## Contract ownership rules

- The owner Unit writes and changes its spec in `contracts/`; a change to a spec is in the same pull request as the code that needs it (project rule: contract first).
- Additive changes (a new optional field, a new enum value consumers can ignore, a new operation) keep the version; consumers ignore unknown fields and treat unknown enum values as a generic case.
- A breaking change (removing or renaming a field, a new required field, a changed meaning) needs a new path version served beside the old one until every consumer moved; in this intent no breaking change is planned.
- C1 is complete at v1 now (Q2): U2 may leave the phase-2 fields empty and U7 fills them, so U4 is never broken.
- C2 is owned by U2 because SearchService is its main consumer; implementing Units validate against it with contract tests.
- Provider adapters (U3, U5) and the SkyRoute Air services (U6, U9) are tested against C2; the WebApp is tested against C1, C3 and C4 (team practices).

## Open questions

| Contract | Question | Blocks |
| --- | --- | --- |
| C4 | Exact retry budget of ticketing against the hold: a payment approved in the last seconds before `heldUntil` may leave no time for the two retries; it then fails as `TICKETING_FAILED` with a refund (accepted by Q4) | None (behavior defined); revisited in U11 Functional Design |
| C1 | Which Ignav and SerpApi fields map to `carrierName` and `aircraft` depends on their responses | U3, U5 (mapping only) |
| C1 | Ignav needs up to 12 s: should faster providers' results be shown first and completed later, instead of one answer that waits for the slowest? Decided on 2026-12-28: one answer in phase 2 (U7 Functional Design, Q1) | None; F4-6 may change it in phase 4 |

## Later corrections

Made in U3, because Ignav gives no booking link with its search. The files in `contracts/openapi/` are the source of truth.

| Contract | Correction |
| --- | --- |
| C1 | New `POST /offers/{offerId}/booking-link`; `Offer` may carry `bookingLinkOnRequest: true`, and an absent `bookingLink` means "Link unavailable" only when that is absent too; new problem `/problems/provider-paused` |
| C2 | New `POST /offers/booking-link`; `ProviderOffer` may carry `bookingToken`; the `502` problem may carry `realCall: true` |
| C8 | The gateway waits 5 s for `search-service` instead of 4 s, and `search-service` 4 s for each provider instead of 3 s |

Made on 2026-12-22, after real calls to Ignav (ADR 0007, second amendment).

| Contract | Correction |
| --- | --- |
| C2 | The `502` and the `410` carry `realCall: true` whenever a request was sent to the real provider, also after a timeout |
| C8 | The gateway waits 13.5 s for `search-service`; `search-service` waits 12.3 s for a search at Ignav and 6.3 s for a booking link |

## Documentation update list (end of Inception)

`docs/04-api-contracts.md`: booking request without document number or phone and with seats per flight; `payment.*` events moved to phase 4; `GET /internal/v1/health/provider` removed from the MVP; `POST /offers/{id}/booking-link` was removed here and is back since U3; new problem types; the price-confirmation and personal-data operations; currencies limited to USD, EUR and COP.

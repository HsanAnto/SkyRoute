# Components - SkyRoute MVP

Upstream inputs: `inception/requirements-analysis/requirements.md` (FR1 to FR16, NFR1 to NFR17), `inception/user-stories/stories.md` (US1.1 to US4.14, defaults D1 to D8), `inception/practices-discovery/team-practices.md` (hexagonal layout, testing posture), `inception/refined-mockups/mockups.md` (screens S0 to S7), and the project documentation `docs/02-architecture.md` (services and owned data), `docs/03-providers.md`, `docs/05-flows.md`, ADRs 0001 to 0006. Answers: `domain-design-questions.md` Q1 to Q5. Decisions: `decisions.md` ADR-001 to ADR-006.

Scope: the components built in phases 0 to 3. `notification-service`, `price-alert-service` and `provider-duffel` belong to phase 4 and are not part of this catalogue (requirements section 6). The phase 0 stubs of `search-service` and `provider-ignav` are early versions of the components below, not separate components (team practices, Walking Skeleton).

## Part A - Catalogue

```yaml
components:
  - name: WebApp
    summary: Angular single-page application for travelers (screens S0 to S7)
    behaviour: >
      Holds no business data of its own. Validates forms before sending (passenger mix, dates,
      birth-date age bands against the last flight date), renders search results as returned,
      keeps the search in the page address, drives sign-in with Authorization Code and PKCE,
      sends a new Idempotency-Key per booking and payment attempt and reuses it on retry, shows
      the hold countdown from the server's expiry time, and never stores card numbers beyond the
      payment request. Adds no correlation ID itself; reads it from responses for the skeleton page.
    responsibilities:
      - Search form, results, filters, sorting and provider status strip
      - Seat selection with the traveler list, checkout, confirmation and My bookings
      - Sign-in redirect and token handling
    depends_on:
      - component: ApiGateway
        interaction: Every API call (search, airports, seat map, bookings, payments)
        style: sync
    dependents: []
    external_dependencies:
      - name: Keycloak
        kind: third-party-api
        purpose: Hosted sign-in and sign-up, token issuance
    entities: []

  - name: ApiGateway
    summary: Single entry point for the browser
    behaviour: >
      Routes /api/v1/** to the owning component, allows CORS from the frontend origin only,
      creates X-Correlation-Id when absent and forwards it, validates the JWT on booking and
      payment routes and answers 401 without a valid token, leaves search, airports, offers and
      seat maps public, and passes the authenticated user ID downstream. Holds no business logic.
    responsibilities:
      - Routing, CORS, JWT validation, correlation ID creation
    depends_on:
      - component: SearchService
        interaction: Search and airport lookup routes
        style: sync
      - component: BookingService
        interaction: Booking, payment and My bookings routes (authenticated)
        style: sync
      - component: SkyRouteAir
        interaction: Public read-only seat map route GET /api/v1/flights/{flightId}/seats
        style: sync
    dependents:
      - component: WebApp
        interaction: All browser API calls
    external_dependencies:
      - name: Keycloak
        kind: third-party-api
        purpose: JWT signing keys for token validation
    entities: []

  - name: SearchService
    summary: Orchestrates flight search across providers
    behaviour: >
      Validates the search request (airports, dates up to 330 days ahead, passenger rules, cabin,
      currency USD, EUR or COP). Before calling a provider it checks that provider's lifetime,
      monthly and daily quota counters and skips it with SKIPPED_QUOTA at 90 percent or at the
      daily cap. Calls active providers in parallel (12.3 s for Ignav, 4 s for each other) with one retry only
      after a fast failure, inside the gateway's 13.5 s; a circuit breaker per provider.
      Serves Ignav and SerpApi from a 30-minute cache keyed by provider, route, dates, passenger
      counts, cabin and currency; never caches SkyRoute Air. Counts every real call that was sent.
      Converts prices to the requested currency with the fixed rates and marks them approximate,
      groups offers by itinerary fingerprint, tags Cheapest, Fastest and Best, sorts
      deterministically, and answers COMPLETE, PARTIAL or 503 when no provider answered.
      Serves airport suggestions from its own airport list. Exposes per-provider metrics.
    responsibilities:
      - Search validation, fan-out, timeouts, retries and circuit breakers
      - Provider quota counting and skipping
      - Result caching, currency conversion, de-duplication, tagging and sorting
      - Airport lookup
    depends_on:
      - component: IgnavAdapter
        interaction: Search Ignav through the internal provider contract
        style: sync
      - component: SerpApiAdapter
        interaction: Search SerpApi Google Flights through the internal provider contract
        style: sync
      - component: SkyRouteAir
        interaction: Search the simulated airline through the internal provider contract
        style: sync
    dependents:
      - component: ApiGateway
        interaction: Search and airport routes
    external_dependencies:
      - name: Redis
        kind: cache
        purpose: Per-provider result cache and quota counters
      - name: Fixed exchange-rate configuration
        kind: other
        purpose: Rates for USD, EUR and COP, the same file BookingService reads
    entities:
      - name: Airport
        identifier: iataCode
        attributes: [iataCode, name, city, country, searchKey]
      - name: ProviderQuota
        identifier: providerId
        attributes: [providerId, lifetimeUsed, lifetimeLimit, monthUsed, monthLimit, dayUsed, dailyCap, period]
      - name: CachedSearchResult
        identifier: cacheKey
        attributes: [cacheKey, providerId, offers, storedAt, expiresAt]

  - name: IgnavAdapter
    summary: Translates the internal provider contract to the Ignav API
    behaviour: >
      Anti-corruption layer for Ignav. Calls WireMock in the local and test profiles unless real
      calls are switched on, reports in every answer whether the call was real, returns offers in
      Ignav's own currency with a booking token, looks up the booking link in a separate operation,
      and maps Ignav errors to the contract's
      error kinds. Reads its API key only from the environment.
    responsibilities:
      - Request and response mapping for Ignav
      - Real or simulated call mode
    depends_on: []
    dependents:
      - component: SearchService
        interaction: Provider search
    external_dependencies:
      - name: Ignav API
        kind: third-party-api
        purpose: Real fares and booking links
      - name: WireMock
        kind: other
        purpose: Default stand-in in local and test profiles
    entities: []

  - name: SerpApiAdapter
    summary: Translates the internal provider contract to SerpApi Google Flights
    behaviour: >
      Anti-corruption layer for SerpApi, with the same rules as IgnavAdapter: WireMock by default,
      reports real or simulated calls, returns offers in the provider's currency with booking
      links, maps errors, API key from the environment only. Phase 2.
    responsibilities:
      - Request and response mapping for SerpApi
      - Real or simulated call mode
    depends_on: []
    dependents:
      - component: SearchService
        interaction: Provider search
    external_dependencies:
      - name: SerpApi Google Flights API
        kind: third-party-api
        purpose: Real fares and booking links
      - name: WireMock
        kind: other
        purpose: Default stand-in in local and test profiles
    entities: []

  - name: SkyRouteAir
    summary: Simulated airline with schedules, prices, seat inventory, holds and ticketing
    behaviour: >
      Generates daily schedules across its 15 airports and prices each flight by base fare times
      load factor times advance-purchase factor, in USD. Answers the internal provider search
      contract. Serves public seat maps. Holds all seats of a booking in one database transaction,
      each seat with a single conditional update that succeeds only when the seat is free or its
      heldUntil has passed; heldUntil is set to 10 minutes 30 seconds. On any failed seat the whole
      hold rolls back and the answer names the taken seat. Returns the current price with the hold.
      Releases seats on request, issues a 6-character PNR on ticketing, and applies chaos latency
      and error rates from the environment. Every mutating call carries the booking ID as an
      idempotency key, so repeating it changes nothing.
    responsibilities:
      - Schedules, pricing and the internal provider search contract
      - Seat maps, holds, releases and ticketing
      - Chaos mode
    depends_on: []
    dependents:
      - component: SearchService
        interaction: Provider search
      - component: BookingService
        interaction: Hold, release, re-price and ticket
      - component: ApiGateway
        interaction: Public seat map
    external_dependencies:
      - name: PostgreSQL (skyroute_air database)
        kind: database
        purpose: Routes, flights and seat inventory
    entities:
      - name: Route
        identifier: routeId
        attributes: [routeId, origin, destination, baseFare, aircraftType, departureTime, durationMinutes]
      - name: Flight
        identifier: flightId
        attributes: [flightId, flightNumber, departureAt, arrivalAt, aircraftType, loadFactor]
        references: []
      - name: Seat
        identifier: seatId
        attributes: [seatId, flightId, row, letter, seatType, surcharge, status, holdRef, heldUntil, version]
      - name: Ticket
        identifier: pnr
        attributes: [pnr, holdRef, issuedAt, seatIds]

  - name: BookingService
    summary: Booking lifecycle and the orchestrated booking saga
    behaviour: >
      Owns the booking state machine CREATED, SEAT_HELD, PAYMENT_PENDING, CONFIRMED, CANCELLED,
      EXPIRED and FAILED. Requires an Idempotency-Key on create and pay, returns the stored answer
      for a repeat within 24 hours and 422 for the same key with a different body. Validates the
      passenger list (1 to 9, at least one adult, infants no more than adults, age bands against
      the last flight date). Asks SkyRouteAir to hold every seat, converts the SkyRoute Air total
      to the traveler's currency, and asks for confirmation when the price changed. Calls
      PaymentService directly; a decline returns the booking to SEAT_HELD and the third decline
      cancels with PAYMENT_FAILED; a timeout keeps PAYMENT_PENDING and is not a decline. An
      approved payment leads to ticketing and CONFIRMED with the PNR. Runs the expiry job: a
      booking without a payment in progress expires at 10 minutes, a paying booking gets 30
      seconds more. Releases seats whenever a booking ends without confirmation; cancelling a
      confirmed booking asks PaymentService to mark the payment refunded. A traveler reads and
      changes only their own bookings. Writes each event for SEAT_HELD (first entry only),
      CONFIRMED, CANCELLED and EXPIRED to the outbox in the same transaction as the state change,
      and a publisher sends them to the booking-events topic, with no personal data in events.
    responsibilities:
      - Booking state machine and saga steps with compensation
      - Idempotency of booking mutations
      - Hold expiry job
      - Outbox and event publishing
      - Booking queries and cancellation for the signed-in traveler
    depends_on:
      - component: SkyRouteAir
        interaction: Hold, release, re-price and ticket seats
        style: sync
      - component: PaymentService
        interaction: Authorize and refund simulated payments
        style: sync
    dependents:
      - component: ApiGateway
        interaction: Booking, payment and My bookings routes
    external_dependencies:
      - name: PostgreSQL (booking database)
        kind: database
        purpose: Bookings, idempotency records, outbox
      - name: Amazon SNS (LocalStack)
        kind: queue
        purpose: Booking-events topic
      - name: Fixed exchange-rate configuration
        kind: other
        purpose: Converting the SkyRoute Air total to the traveler's currency
    entities:
      - name: Booking
        identifier: bookingId
        attributes: [bookingId, userId, status, flightIds, passengers, seatAssignments, contactEmail, total, currency, declinedAttempts, holdExpiresAt, holdRef, pnr, cancelReason, createdAt, updatedAt]
        references:
          - entity: Flight
            owned_by: SkyRouteAir
            relationship: each Booking is for one or two Flights of an offer
          - entity: Seat
            owned_by: SkyRouteAir
            relationship: each seated passenger holds one Seat per Flight
          - entity: Ticket
            owned_by: SkyRouteAir
            relationship: a confirmed Booking has one Ticket, identified by its PNR
          - entity: Payment
            owned_by: PaymentService
            relationship: a Booking has zero or more Payment attempts
      - name: BookingIdempotencyRecord
        identifier: idempotencyKey
        attributes: [idempotencyKey, userId, requestHash, responseStatus, responseBody, expiresAt]
      - name: OutboxEvent
        identifier: eventId
        attributes: [eventId, aggregateId, type, version, occurredAt, correlationId, payload, sentAt]
        references:
          - entity: Booking
            owned_by: BookingService
            relationship: each OutboxEvent records one state change of one Booking

  - name: PaymentService
    summary: Simulated, idempotent payments with test cards
    behaviour: >
      Decides by test card: 4242 4242 4242 4242 approves, 4000 0000 0000 0002 declines,
      4000 0000 0000 9995 times out, any other number is declined as not a test card. Requires an
      Idempotency-Key and returns the stored answer for a repeat. Stores only the last four digits
      and the brand; the full number and CVC never reach storage, logs or traces. Marks a payment
      refunded on request; refunding twice changes nothing.
    responsibilities:
      - Payment authorization by test card
      - Idempotency of payment requests
      - Simulated refunds
    depends_on: []
    dependents:
      - component: BookingService
        interaction: Authorize and refund
    external_dependencies:
      - name: PostgreSQL (payment database)
        kind: database
        purpose: Payments and idempotency records
    entities:
      - name: Payment
        identifier: paymentId
        attributes: [paymentId, bookingId, amount, currency, cardLast4, cardBrand, status, refundedAt, createdAt]
        references:
          - entity: Booking
            owned_by: BookingService
            relationship: each Payment belongs to one Booking, referenced by ID only
      - name: PaymentIdempotencyRecord
        identifier: idempotencyKey
        attributes: [idempotencyKey, requestHash, responseStatus, responseBody, expiresAt]
```

## Part B - Human-readable view

### Component Diagram

```mermaid
graph LR
  WebApp -->|all API calls| ApiGateway
  ApiGateway -->|search, airports| SearchService
  ApiGateway -->|bookings, payments| BookingService
  ApiGateway -->|public seat map| SkyRouteAir
  SearchService -->|provider search| IgnavAdapter
  SearchService -->|provider search| SerpApiAdapter
  SearchService -->|provider search| SkyRouteAir
  BookingService -->|hold, release, ticket| SkyRouteAir
  BookingService -->|authorize, refund| PaymentService
```

Text fallback: WebApp calls ApiGateway. ApiGateway calls SearchService, BookingService and SkyRouteAir (seat map only). SearchService calls IgnavAdapter, SerpApiAdapter and SkyRouteAir. BookingService calls SkyRouteAir and PaymentService. No cycles.

### Component Summary

| Component | Purpose | Depends On | Dependents | Entities Owned |
| --- | --- | --- | --- | --- |
| WebApp | Traveler UI, screens S0 to S7 | ApiGateway | - | - |
| ApiGateway | Entry point, routing, JWT, CORS, correlation ID | SearchService, BookingService, SkyRouteAir | WebApp | - |
| SearchService | Search fan-out, quotas, cache, conversion, ranking, airports | IgnavAdapter, SerpApiAdapter, SkyRouteAir | ApiGateway | Airport, ProviderQuota, CachedSearchResult |
| IgnavAdapter | Ignav anti-corruption layer | - | SearchService | - |
| SerpApiAdapter | SerpApi anti-corruption layer (phase 2) | - | SearchService | - |
| SkyRouteAir | Simulated airline: schedules, seats, holds, tickets, chaos | - | SearchService, BookingService, ApiGateway | Route, Flight, Seat, Ticket |
| BookingService | Booking state machine, saga, expiry, outbox | SkyRouteAir, PaymentService | ApiGateway | Booking, BookingIdempotencyRecord, OutboxEvent |
| PaymentService | Simulated payments and refunds | - | BookingService | Payment, PaymentIdempotencyRecord |

### Entity Ownership

| Entity | Owning Component | Identifier | Attributes | References |
| --- | --- | --- | --- | --- |
| Airport | SearchService | iataCode | iataCode, name, city, country, searchKey | - |
| ProviderQuota | SearchService | providerId | lifetimeUsed, lifetimeLimit, monthUsed, monthLimit, dayUsed, dailyCap, period | - |
| CachedSearchResult | SearchService | cacheKey | providerId, offers, storedAt, expiresAt | - |
| Route | SkyRouteAir | routeId | origin, destination, baseFare, aircraftType, departureTime, durationMinutes | - |
| Flight | SkyRouteAir | flightId | flightNumber, departureAt, arrivalAt, aircraftType, loadFactor | - |
| Seat | SkyRouteAir | seatId | flightId, row, letter, seatType, surcharge, status, holdRef, heldUntil, version | - |
| Ticket | SkyRouteAir | pnr | holdRef, issuedAt, seatIds | - |
| Booking | BookingService | bookingId | userId, status, flightIds, passengers, seatAssignments, contactEmail, total, currency, declinedAttempts, holdExpiresAt, holdRef, pnr, cancelReason | Flight, Seat, Ticket (SkyRouteAir); Payment (PaymentService) |
| BookingIdempotencyRecord | BookingService | idempotencyKey | userId, requestHash, responseStatus, responseBody, expiresAt | - |
| OutboxEvent | BookingService | eventId | aggregateId, type, version, occurredAt, correlationId, payload, sentAt | Booking |
| Payment | PaymentService | paymentId | bookingId, amount, currency, cardLast4, cardBrand, status, refundedAt | Booking (by ID) |
| PaymentIdempotencyRecord | PaymentService | idempotencyKey | requestHash, responseStatus, responseBody, expiresAt | - |

Passengers and seat assignments are value objects inside the Booking aggregate. Offers are values passed through the search answer, not stored entities. The traveler's identity is the Keycloak subject (`userId`), owned by Keycloak.

### External Dependencies

| Component | Dependency | Kind | Purpose |
| --- | --- | --- | --- |
| WebApp | Keycloak | third-party-api | Sign-in and tokens |
| ApiGateway | Keycloak | third-party-api | JWT signing keys |
| SearchService | Redis | cache | Result cache and quota counters |
| SearchService | Fixed exchange-rate configuration | other | Currency conversion |
| IgnavAdapter | Ignav API, WireMock | third-party-api, other | Fares and links; default stand-in |
| SerpApiAdapter | SerpApi API, WireMock | third-party-api, other | Fares and links; default stand-in |
| SkyRouteAir | PostgreSQL `skyroute_air` | database | Inventory |
| BookingService | PostgreSQL `booking` | database | Bookings, idempotency, outbox |
| BookingService | Amazon SNS on LocalStack | queue | Booking-events topic |
| BookingService | Fixed exchange-rate configuration | other | Total conversion at hold time |
| PaymentService | PostgreSQL `payment` | database | Payments, idempotency |

The exchange-rate configuration is one file mounted read-only into both services; it is configuration, not shared domain code (project rule: services share only contracts).

### Rationale

| Component | Why it is a separate building block |
| --- | --- |
| WebApp | Distinct technology and release cycle; no business data |
| ApiGateway | Cross-cutting concerns (auth, CORS, correlation) kept out of every service |
| SearchService | Read-only, high-volume concern with its own data (cache, quotas, airports) and change rate driven by providers |
| IgnavAdapter, SerpApiAdapter | Each external API changes on its own schedule; an anti-corruption layer per provider keeps the provider model out of search (ADR 0002) |
| SkyRouteAir | Plays the role of an external airline; owns inventory and the seat concurrency rule; must be replaceable by a real airline behind the same contract |
| BookingService | Owns the booking state machine and saga, the strongest consistency rules in the system (ADR 0006) |
| PaymentService | Distinct data with its own security rule (card data) and its own idempotency |

Alternatives Rejected (details in `decisions.md`): merging SkyRouteAir seat holds into BookingService; one generic adapter for all providers; quota enforcement inside each adapter; routing the seat map through BookingService; conversion inside adapters.

## Assumptions & Open Questions

- The API answer for a cancel attempted during payment is left to Functional Design (story review R-01, accepted as risk).
- Ticketing failure after an approved payment (story review R-02, accepted as risk) is handled in BookingService's saga with a refund and seat release; its exact states are set in Functional Design.

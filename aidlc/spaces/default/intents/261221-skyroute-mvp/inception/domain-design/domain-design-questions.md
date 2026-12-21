# Domain Design - Questions

Inputs read: `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md` (US1.1 to US4.14, defaults D1 to D8), `inception/practices-discovery/team-practices.md`, `inception/refined-mockups/mockups.md`, and the project documentation `docs/02-architecture.md`, `docs/03-providers.md`, `docs/05-flows.md` and ADRs 0001 to 0006.

Already decided and not asked again: one service per responsibility and one database per service (ADR 0001); providers behind one adapter contract (ADR 0002); SNS and SQS with a transactional outbox (ADR 0003); orchestrated saga in `booking-service` (ADR 0006); the service list and owned data in `docs/02`; hexagonal layout inside each service. The questions below are the boundary calls those documents leave open for the MVP.

## Q1. [Architect] Who counts and enforces provider quotas (FR4.2 to FR4.5)

A. `search-service`: it already decides which providers to call; it keeps the counters in its Redis and skips a provider before calling it. Adapters only report whether a call was real or answered by WireMock
B. Each provider adapter counts its own real calls and answers "skipped for quota" itself; `search-service` only reads the status
C. Not yet defined
X. Other (please specify)

[Answer]: A. `search-service`: it already decides which providers to call; it keeps the counters in its Redis and skips a provider before calling it. Adapters only report whether a call was real or answered by WireMock

## Q2. [Architect] Who owns the 10-minute hold expiry (FR10.4, D2)

A. Both, each for its own data: `skyroute-air` stores `heldUntil` on each seat, so an expired seat can be held again by a single conditional update even before any job runs; `booking-service` runs the expiry job that moves the booking to `EXPIRED` (respecting the 30-second payment grace) and asks `skyroute-air` to release the seats
B. Only `booking-service`: seats stay held until booking-service releases them; `skyroute-air` has no clock
C. Only `skyroute-air`: it expires holds and `booking-service` learns about it when it next asks
D. Not yet defined
X. Other (please specify)

[Answer]: X. Option 1, with one fix: skyroute-air's heldUntil must cover the 30 s payment grace (set it to 10 min + 30 s, or extend it when payment starts), so a seat cannot be re-held by someone else while its payment is still finishing.

## Q3. [Architect] How the public seat map reaches the browser (FR10.1)

A. The gateway routes `GET /api/v1/flights/{flightId}/seats` straight to `skyroute-air`, read-only and public; holds and bookings only go through `booking-service`
B. `booking-service` exposes the seat map and calls `skyroute-air` for it, so the browser never reaches a provider directly
C. Not yet defined
X. Other (please specify)

[Answer]: A. The gateway routes `GET /api/v1/flights/{flightId}/seats` straight to `skyroute-air`, read-only and public; holds and bookings only go through `booking-service`

## Q4. [Architect] Where currency conversion happens (FR3.6, D6)

A. In `search-service` for search results (adapters return the provider's own currency; search converts with the fixed rates and marks "approx."), and in `booking-service` for the SkyRoute Air total at hold time, both reading the same rate configuration file
B. In every adapter, which returns prices already in the requested currency
C. Not yet defined
X. Other (please specify)

[Answer]: A. In `search-service` for search results (adapters return the provider's own currency; search converts with the fixed rates and marks "approx."), and in `booking-service` for the SkyRoute Air total at hold time, both reading the same rate configuration file

## Q5. [Architect] Follow-up to Q2: how the seat hold covers the 30-second payment grace

Your Q2 answer names two ways. Either way, a seat can no longer be taken by someone else while its payment finishes, so the D2 case "a seat was taken meanwhile, payment refunded" disappears.

A. Fixed: `skyroute-air` sets `heldUntil` to 10 minutes 30 seconds when the hold is made; `booking-service` still expires the booking at 10 minutes when no payment is in progress and releases the seats at once, so the extra 30 seconds only matter for a booking that is paying. One call, no extra round trip
B. Extend on payment: `heldUntil` is 10 minutes; when payment starts, `booking-service` asks `skyroute-air` to extend the hold to the booking's expiry plus 30 seconds. Seats are never held past 10 minutes unless a payment is running, at the cost of one more call (and its failure case) before every payment
C. Not yet defined
X. Other (please specify)

[Answer]: A. Fixed: `skyroute-air` sets `heldUntil` to 10 minutes 30 seconds when the hold is made; `booking-service` still expires the booking at 10 minutes when no payment is in progress and releases the seats at once, so the extra 30 seconds only matter for a booking that is paying. One call, no extra round trip

## Consolidated Summary Confirmation

- Components follow the service list in `docs/02-architecture.md` for the MVP: frontend, gateway, search, three provider adapters (Ignav, SerpApi, SkyRoute Air), booking and payment. Notification, price alerts and Duffel are phase 4 and stay out.
- Quotas: `search-service` owns the lifetime, monthly and daily counters in its Redis and skips a provider before calling it; adapters only report whether a call was real or answered by WireMock.
- Hold expiry: `skyroute-air` stores `heldUntil` per seat, set to 10 minutes 30 seconds, so an expired seat can be held again by a single conditional update; `booking-service` runs the expiry job: a booking with no payment in progress expires at 10 minutes and its seats are released at once; a paying booking gets the 30-second grace, during which nobody else can take its seats. The D2 case "seat taken meanwhile, payment refunded" no longer happens.
- Seat map: the gateway routes `GET /api/v1/flights/{flightId}/seats` straight to `skyroute-air`, read-only and public; holds go only through `booking-service`.
- Currency: `search-service` converts search results and marks them "approx."; `booking-service` converts the SkyRoute Air total at hold time; both read the same fixed-rate configuration.
- Each service owns its entities and data; booking and payment each own their idempotency records; `booking-service` owns the outbox.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

# Contract Design - Questions

Inputs read: `inception/units-generation/unit-of-work.md` and `unit-of-work-dependency.md` (12 Units, 15 edges, integration points), `inception/domain-design/components.md` and `decisions.md`, `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md` (defaults D1 to D8), and `docs/04-api-contracts.md` (first version of the public API, internal provider contract and events).

Already decided and not asked again: REST/JSON with `camelCase`, ISO-8601, money as `{ amount: "<decimal string>", currency }`, RFC 9457 Problem Details, version in the path (`/api/v1`, `/internal/v1`) (`docs/04`, team practices); every adapter and SkyRoute Air answers the one internal provider contract (ADR 0002); booking events on SNS with the `docs/04` envelope (ADR 0003); `Idempotency-Key` on booking and payment mutations (project rule); timeouts and retries from `docs/02` (booking to SkyRoute Air 2 s, no retry; booking to payment 3 s, one retry with the same key); booking links come with the search results, so `POST /offers/{id}/booking-link` is not needed (FR4.6); booking request fields follow FR14.1 (no document number, no phone); payment events wait for phase 4 (requirements answer Q8).

## Q1. [Architect] Offer details on the seat-selection page (S3) after a reload

A. Keep `GET /api/v1/offers/{offerId}` from `docs/04`: `search-service` asks the owning provider again through `GET /internal/v1/offers/{providerOfferId}` and returns the offer with a fresh price; S3 reloads from its address alone
B. No offer endpoint: S3 keeps the offer in the browser's session storage; a reload in a new tab goes back to the results page
C. Not yet defined
X. Other (please specify)

[Answer]: A. Keep `GET /api/v1/offers/{offerId}` from `docs/04`: `search-service` asks the owning provider again through `GET /internal/v1/offers/{providerOfferId}` and returns the offer with a fresh price; S3 reloads from its address alone

## Q2. [Architect] How the search answer grows from phase 1 to phase 2

A. Define the full v1 answer now, with the phase-2 fields (`alsoAvailableAt`, `tags`, provider `fromCache`, `approximate`) optional; U2 may leave them empty and U7 fills them, so no change breaks U4
B. Phase 1 publishes a smaller v1; U7 adds fields later as an additive change
C. Not yet defined
X. Other (please specify)

[Answer]: A. Define the full v1 answer now, with the phase-2 fields (`alsoAvailableAt`, `tags`, provider `fromCache`, `approximate`) optional; U2 may leave them empty and U7 fills them, so no change breaks U4

## Q3. [Architect] Cancelling while a payment is in progress (open point from the reviews)

A. `POST /bookings/{id}/cancel` answers `409` with problem type `/problems/payment-in-progress` while the booking is `PAYMENT_PENDING`; the UI already disables the button
B. The cancel is accepted and applied after the payment finishes
C. Not yet defined
X. Other (please specify)

[Answer]: A. `POST /bookings/{id}/cancel` answers `409` with problem type `/problems/payment-in-progress` while the booking is `PAYMENT_PENDING`; the UI already disables the button

## Q4. [Architect] Payment approved but ticketing fails (open point from the reviews)

A. The booking ends `FAILED` with reason `TICKETING_FAILED`, the payment is marked refunded, and the seats are released; `POST /bookings/{id}/payment` answers `200` with that booking state, and the page says "We could not issue your ticket. Your payment was refunded."
B. The booking stays `PAYMENT_PENDING` and ticketing is retried by the expiry job until it succeeds or the grace ends
C. Not yet defined
X. Other (please specify)

[Answer]: X. Combine both: retry the idempotent ticketing call up to 2 times with a short backoff, within the 30 s payment grace. If it still fails, the booking becomes FAILED (TICKETING_FAILED), the payment is marked refunded and the seats are released, and the page explains it.

## Ambiguity check

- Q4 "short backoff": made concrete as 1 s before the first retry and 2 s before the second, each ticketing call with the 2 s timeout from `docs/02`, so the worst case is about 9 s. Retries also stop when the seat hold (`heldUntil`) is reached; a lapsed hold counts as a ticketing failure. Shown in the summary below for confirmation.

## Consolidated Summary Confirmation

Eight contracts for the MVP:

| # | Contract | Provider Unit | Consumer | Mechanism |
| --- | --- | --- | --- | --- |
| C1 | Public search API: airports, searches, offer details | U2 (U7 fills phase-2 fields) | WebApp (U4, U8, U12); public web | REST, OpenAPI |
| C2 | Internal provider contract: search, offer re-check, holds, release, ticket | U2 owns; U3, U5, U6, U9 implement | SearchService (U2, U7), BookingService (U11) | REST, OpenAPI |
| C3 | Public seat map | U9 | WebApp (U12); public web | REST, OpenAPI |
| C4 | Public booking API: create, list, details, pay, cancel, delete my data | U11 | WebApp (U12); public web | REST, OpenAPI, JWT |
| C5 | Internal payment API: authorize, read, refund | U10 | BookingService (U11) | REST, OpenAPI |
| C6 | Booking events: seat-held, confirmed, cancelled, expired | U11 | No consumer in the MVP (notification is phase 4) | SNS, AsyncAPI and JSON Schema |
| C7 | Exchange-rate configuration file | U2 | SearchService, BookingService | Shared schema, read-only file |
| C8 | Gateway headers: correlation ID, user ID | U1 | Every service | HTTP headers |

- Q1: `GET /api/v1/offers/{offerId}` stays; search re-asks the owning provider for a fresh price, so S3 reloads from its address.
- Q2: the full v1 search answer is defined now; phase-2 fields are optional, filled by U7.
- Q3: cancel during `PAYMENT_PENDING` answers `409 /problems/payment-in-progress`.
- Q4: after an approved payment, ticketing is retried up to 2 times (1 s, then 2 s backoff, 2 s timeout each, never past the seat hold); if it still fails the booking is `FAILED` with `TICKETING_FAILED`, the payment is marked refunded, the seats are released, and the payment answer carries that state so the page can say "We could not issue your ticket. Your payment was refunded."
- Versioning: additive changes keep the version and consumers ignore unknown fields; a breaking change needs a new path version (`v2`) served beside `v1` until its consumers move.
- Booking request per FR14.1: passengers with type, first name, last name, birth date and a seat per flight; one contact email; no document number or phone.
- `payment.*` events and `POST /offers/{id}/booking-link` are not in the MVP contracts; both are listed for the end-of-Inception documentation update of `docs/04`.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

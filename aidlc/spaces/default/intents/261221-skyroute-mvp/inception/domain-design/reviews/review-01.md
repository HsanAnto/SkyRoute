## Review

**Verdict:** READY
**Reviewer:** aidlc-architecture-reviewer-agent
**Date:** 2026-12-21
**Iteration:** 1
**Verdict Dictated:** no

### Findings

| ID | Severity | Location | Finding | Required action | Status |
|---|---|---|---|---|---|
| R-01 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/inception/domain-design/decisions.md > ADR-003 Decision and Consequences; components.md > SkyRouteAir behaviour and BookingService behaviour | The grace deadline and the seat `heldUntil` are the same instant. BookingService gives a paying booking 30 s after 10 min, and SkyRouteAir sets `heldUntil` to 10 min 30 s. A payment approved at the end of the grace is followed by a ticketing call, so the confirm call can reach a seat whose hold has already lapsed and been re-held. ADR-003 states that nobody can take a seat while its payment is finishing. That holds for the payment, not for ticketing, and it leaves no margin for clock skew between the two services. The booking clock is also not tied to the hold answer. | State what anchors `holdExpiresAt` (derive it from the hold answer's own expiry, minus the grace). Give `heldUntil` a margin beyond the grace that covers the ticketing call, or end the grace early enough to leave time for ticketing. Say what happens when ticketing finds the hold lapsed (refund and EXPIRED or FAILED). Narrow the ADR claim to match. | New |
| R-02 | Major | aidlc/spaces/default/intents/261221-skyroute-mvp/inception/domain-design/components.md > PaymentService (no events) and BookingService depends_on; decisions.md > ADR-001 | docs/02-architecture.md and docs/04-api-contracts.md have payment-service publish `payment.succeeded` and `payment.failed`, with booking-service as a consumer. The catalogue drops these: PaymentService is called synchronously and has no outbox, and BookingService has no payment-event consumer. This changes the documented saga and event table, and no ADR records it. It also affects the rule that publishing goes through an outbox with idempotent consumers. The timeout case, where a payment finishes after BookingService stopped waiting, is the one case where a late async result would matter. | Add a decision recording that payment results travel only on the synchronous call in the MVP, and list `payment.*` as dropped or deferred. State how a late result after a timeout is reconciled (BookingService re-asks PaymentService with the same key). Add this to the documentation update list with ADR-003 and ADR-004. | New |
| R-03 | Minor | components.md > BookingService behaviour (expiry job) | A booking not yet expired by the job (late run, or down) can still start a payment between 10:00 and 10:30 because the seats are still held. The rule that starting a payment is refused after `holdExpiresAt` is not stated. | Add: starting a payment is refused when the current time is past `holdExpiresAt`. Say that the state change to PAYMENT_PENDING and the expiry job use one conditional transition so they cannot both win. | New |
| R-04 | Minor | components.md > SkyRouteAir behaviour; decisions.md > ADR-006 | SkyRouteAir "changes nothing" on a repeated hold, release or ticket call keyed by booking ID, but no entity stores that key. ADR-006 lists idempotency records for BookingService and PaymentService only. | State that `holdRef` equals the booking ID and that `Seat.holdRef` and `Ticket.holdRef` carry the idempotency, or add an entity. Mention this in ADR-006. | New |
| R-05 | Minor | traceability.json > US4.12; components.md > BookingIdempotencyRecord | US4.12 maps only to BookingService and Booking. `BookingIdempotencyRecord.responseBody` (and `userId`) and Booking's `contactEmail` also hold passenger or personal data, so deleting passenger data must reach them. | Add BookingIdempotencyRecord to the US4.12 target. Say in Booking or the ADR-006 security note that stored responses are scrubbed or removed with the deletion. | New |
| R-06 | Minor | decisions.md > ADR-004 Security; components.md > ApiGateway behaviour | ADR-004 says rate limiting applies to the seat-map route as for search. The ApiGateway behaviour does not list rate limiting, and I found no requirement for it. | Remove the claim, or list rate limiting in the gateway behaviour with the requirement it traces to. | New |
| R-07 | Minor | components.md > SearchService external_dependencies (Redis, kind cache); decisions.md > ADR-002 | The lifetime Ignav allowance is a one-time total kept in a cache store. ADR-002 notes the loss risk but defers it to NFR Requirements. The kind `cache` understates that SearchService keeps durable counters. | Record in the ADR that the Redis counters must be persistent, or that the lifetime counter has a durable home. Do not leave it as an open question. | New |

### Validation Tool Results

| Tool | Result | Interpretation |
|---|---|---|
| Manual catalogue check (names, depends_on/dependents symmetry, acyclic graph) | PASS | 8 unique names. Every edge is mirrored on both sides (WebApp, ApiGateway, SearchService, BookingService, SkyRouteAir, PaymentService, adapters). The graph is acyclic. |
| Manual entity check | PASS | 12 entities, each owned once with an identifier. Cross-owner references (Booking to Flight, Seat, Ticket, Payment) are declared under the owner. Infrastructure appears only as external_dependencies. |
| Story coverage (traceability.json) | PASS | 36 of 36 stories are mapped. US1.4 is N/A with a justification. |
| Cross-check against docs and ADRs 0001-0006 | 1 gap | Payment events are missing (second Major). Quota, seat-map and conversion decisions are consistent with docs/03 and docs/05. |

### Summary

The catalogue is well formed, acyclic, and covers every story. The answers Q1 to Q5 are reflected faithfully, and the ADRs have context, consequences and alternatives. The two Major points are the zero margin between the payment grace and the seat hold, which ticketing can fall into, and the undocumented removal of payment events. Both can be settled in Functional Design if they are noted in the ADRs first, so the verdict is READY with these to weigh at the gate.

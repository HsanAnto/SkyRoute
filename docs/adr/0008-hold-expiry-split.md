# ADR 0008 - Hold expiry split between booking-service and skyroute-air

**Status:** Accepted
**Date:** 2026-12-21

## Context
A booking holds its seats for 10 minutes. A payment that started before the hold expires may still finish within 30 seconds. A seat whose hold has expired must be bookable again even before any cleanup job runs, and seats are held with a single conditional database update. Two services see the hold: `booking-service` owns the booking and its states, and `skyroute-air` owns the seats.

## Decision
- `skyroute-air` stores `held_until` on each held seat, 10 minutes 30 seconds after the hold. A seat can be held when it is free or its `held_until` has passed, by one conditional update.
- `booking-service` stores the booking's own `holdExpiresAt`, 10 minutes after the hold, and runs the expiry job: a booking with no payment in progress becomes `EXPIRED` at 10 minutes and its seats are released at once; a booking in `PAYMENT_PENDING` gets up to 30 seconds more, and becomes `EXPIRED` with its seats released if no approval arrives by then.
- Both services use server UTC time, and `booking-service` treats `skyroute-air` as the authority on seat state.

## Consequences
- Positive: nobody can take a seat while its payment is finishing, so a paid booking never loses its seat to another traveler.
- Positive: an expired seat is free for others even when the job runs late; no extra call is made before each payment.
- Negative: when `booking-service` is down, an unpaid hold keeps its seats 30 seconds longer than 10 minutes.
- Negative: two clocks must agree, which is why both use server UTC time.
- Security: no change; releasing a seat is an internal call only.

## Alternatives rejected
- Only `booking-service` keeps time: a seat stays held whenever `booking-service` fails to release it, so an expired seat could not be held again before a job runs.
- Only `skyroute-air` keeps time: `booking-service` would not know its booking expired until its next call, so "My bookings" and the checkout could show stale states.
- Extend the hold when the payment starts: tighter use of seats, but one more call and one more failure case before every payment.

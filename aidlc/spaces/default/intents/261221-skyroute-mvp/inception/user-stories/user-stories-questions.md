# User Stories - Plan and Questions

Inputs read: `inception/requirements-analysis/requirements.md`, `inception/practices-discovery/team-practices.md`, `ideation/rough-mockups/wireframes.md` and `user-flow.md`, and the requirements review (findings R-01 to R-08, accepted as risk at approval).

## Story plan

- **Format**: "As a [persona], I want [goal], so that [benefit]", INVEST, 3 to 6 Given/When/Then acceptance criteria each, IDs `US{group}.{seq}` and `AC{group}.{seq}.{n}`.
- **Priority**: MoSCoW from the requirements; trim candidates are Could Have; phases 4 and 5 are Won't Have.
- **Traceability**: every FR and NFR of the requirements maps to at least one story, or is marked Deferred to a named later stage with a reason.
- **Review findings**: the three Major findings of the requirements review change what the acceptance criteria can assert, so they are asked here (Q3 to Q5). The Minor ones are settled with stated defaults inside the stories and listed as assumptions.

## Q1. [Product manager] Personas

A. Three: the anonymous traveler, the registered traveler, and the project owner (you, running and demonstrating the system: start-up, quotas, chaos mode, traces)
B. Two travelers only; foundation and operations work are listed as enabler items, not stories
C. Not yet defined
X. Other (please specify)

[Answer]: A. Three: the anonymous traveler, the registered traveler, and the project owner (you, running and demonstrating the system: start-up, quotas, chaos mode, traces)

## Q2. [Product manager] How stories are grouped

A. One group per phase (0, 1, 2, 3), each story a thin end-to-end slice through backend and frontend
B. By feature area (search, comparison, booking, account), with the phase noted on each story
C. By persona
D. Not yet defined
X. Other (please specify)

[Answer]: A. One group per phase (0, 1, 2, 3), each story a thin end-to-end slice through backend and frontend

## Q3. [Product manager] Search time limit (review finding R-01)

Each provider has 3 seconds, with one retry, and the target is 5 seconds at p95. These do not fit together today.

A. One overall search deadline of 4 seconds. The retry happens inside each provider's 3-second budget and only after a fast failure (connection refused or a server error), never after a timeout
B. No retry during a search; each provider gets one attempt of 3 seconds; overall deadline 3.5 seconds
C. Overall deadline 6 seconds and change the target to 6 seconds at p95
D. Not yet defined
X. Other (please specify)

[Answer]: A. One overall search deadline of 4 seconds. The retry happens inside each provider's 3-second budget and only after a fast failure (connection refused or a server error), never after a timeout

## Q4. [Product manager] Payment and hold edge cases (review finding R-02)

A. A payment timeout keeps the booking in "payment pending"; the traveler can retry with the same request and is never charged twice. A payment that started before the hold ran out may finish: the expiry job leaves a booking in "payment pending" alone for up to 30 seconds. Cancelling is not possible while a payment is in progress (the button is disabled)
B. The hold always wins: at 10 minutes the booking expires even during payment, and an approval that arrives later is refunded automatically
C. Not yet defined
X. Other (please specify)

[Answer]: A. A payment timeout keeps the booking in "payment pending"; the traveler can retry with the same request and is never charged twice. A payment that started before the hold ran out may finish: the expiry job leaves a booking in "payment pending" alone for up to 30 seconds. Cancelling is not possible while a payment is in progress (the button is disabled)

## Q5. [Product manager] Passenger ages (review finding R-03)

A. Adult 12 years or older, child 2 to 11, infant under 2, all measured on the date of the last flight in the booking. At checkout a birth date that does not match the passenger type is rejected with "This birth date does not match an adult/child/infant on the travel date."
B. Adult 18 or older, child 2 to 17, infant under 2, measured the same way
C. No age check: the traveler's choice of type is trusted
D. Not yet defined
X. Other (please specify)

[Answer]: A. Adult 12 years or older, child 2 to 11, infant under 2, all measured on the date of the last flight in the booking. At checkout a birth date that does not match the passenger type is rejected with "This birth date does not match an adult/child/infant on the travel date."

## Consolidated Summary Confirmation

- Three personas: anonymous traveler, registered traveler, and the project owner (start-up, quotas, chaos mode, traces).
- Stories grouped by phase (0 to 3); each is a thin end-to-end slice through backend and frontend.
- Search: one overall deadline of 4 seconds; each provider has 3 seconds, and its single retry happens inside that budget, only after a fast failure, never after a timeout.
- Payment edge cases: a payment timeout keeps the booking in "payment pending" and a retry never charges twice; a payment started before the hold ran out may finish within a 30-second grace; if a seat was taken by someone else in that window, the booking is not confirmed and the payment is marked refunded; no cancelling while a payment is in progress.
- Passenger ages: adult 12 or older, child 2 to 11, infant under 2, measured on the date of the last flight; a mismatched birth date is rejected at checkout with a message naming the type.
- The Minor requirements-review findings are settled inside the stories with stated defaults (for example: when every provider is skipped for quota the page says "Flight sites are paused to protect free usage limits"; the cache key includes currency, cabin and passenger counts; a declined attempt that returns the booking to "seat held" publishes no new event).

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

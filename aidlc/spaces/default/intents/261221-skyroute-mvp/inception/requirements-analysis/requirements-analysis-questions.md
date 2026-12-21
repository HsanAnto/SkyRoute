# Requirements Analysis - Questions

Inputs read: the initial request, `ideation/intent-capture/intent-statement.md`, `ideation/scope-definition/scope-document.md`, `ideation/rough-mockups/wireframes.md`, `inception/practices-discovery/team-practices.md`, and `docs/01` to `docs/07`. Only what those leave open, or where they disagree, is asked.

## Q1. What the documents already settle

- **Functions**: everything in `docs/01` "In scope - MVP" and backlog items F0-1 to F3-11, plus the duration filter (trim candidate) and the booking-events SNS topic pulled into phase 3 (scope document).
- **Public API and flows**: as in `docs/04-api-contracts.md` and `docs/05-flows.md` (search fan-out with partial results, booking saga and states, seat hold by one conditional update, 24-hour idempotency keys, transactional outbox, test cards).
- **Quality targets**: as in `docs/06-non-functional-requirements.md`, measured with the 3 MVP providers; AWS cost and AWS observability rows belong to phase 5.
- **Providers in this intent**: Ignav, SerpApi and SkyRoute Air. Duffel, notifications and price alerts are phase 4.
- **Screens**: as in the approved wireframes; the open points from their review (payment outcome on cancel, declined card, passenger fields, several passengers) are settled below.

A. All correct
B. Some need changing (say which and how)
X. Other (please specify)

[Answer]: A. All correct

## Q2. [Product manager] A declined test card

`docs/05-flows.md` says a declined payment cancels the booking and releases the seat. The wireframes assumed instead that the traveler can try another card while the hold runs. Which one?

A. Follow `docs/05`: a declined payment cancels the booking (reason PAYMENT_FAILED) and releases the seats; the traveler starts again from the seat map
B. Keep the hold: a declined payment returns the booking to "seat held", and the traveler may try another card until the 10 minutes run out
C. Keep the hold for up to 3 declined attempts, then cancel as in A
D. Not yet defined
X. Other (please specify)

[Answer]: C. Keep the hold for up to 3 declined attempts, then cancel as in A

## Q3. [Product manager] Cancelling a confirmed booking

Real refunds are out of scope. What happens to the simulated payment when a confirmed booking is cancelled?

A. The simulated payment is marked as refunded; the booking shows "Cancelled, refunded (simulated)"
B. Nothing happens to the payment; the booking shows "Cancelled" and the dialog says no real money was charged
C. Confirmed bookings cannot be cancelled; only held bookings can
D. Not yet defined
X. Other (please specify)

[Answer]: A. The simulated payment is marked as refunded; the booking shows "Cancelled, refunded (simulated)"

## Q4. [Product manager] Passenger data collected

`docs/04` shows a document number and a phone number in the booking request; the feasibility answer said to collect only what a booking needs. What does checkout ask for?

A. Per passenger: first name, last name, date of birth. Once per booking: contact email. No document number, no phone (update `docs/04`)
B. As `docs/04`: also a document number per passenger and a contact phone
C. As A, plus a contact phone
D. Not yet defined
X. Other (please specify)

[Answer]: A. Per passenger: first name, last name, date of birth. Once per booking: contact email. No document number, no phone (update `docs/04`)

## Q5. [Product manager] Several passengers

The search allows adults, children and infants. How many, and how do infants travel on SkyRoute Air?

A. Up to 9 passengers per search; at least 1 adult; no more infants than adults; infants sit on an adult's lap and get no seat; every other passenger picks a seat on each flight
B. Up to 9 passengers, but booking on SkyRoute Air is limited to 1 passenger in this intent
C. Up to 6 passengers, infant rules as in A
D. Not yet defined
X. Other (please specify)

[Answer]: X. Option 1: up to 9 passengers, at least one adult, no more infants than adults, infants on an adult's lap with no seat. The multi-seat hold is all-or-nothing in a single transaction. Trim candidate for phase 3: limit SkyRoute Air bookings to 1 passenger if the phase runs over.

## Q6. [Product manager] Currencies

A. USD only in this intent
B. USD, EUR and COP, the traveler picks one; providers that do not support it are converted with a fixed configurable rate and the price is flagged as approximate (`docs/03`)
C. Not yet defined
X. Other (please specify)

[Answer]: B. USD, EUR and COP, the traveler picks one; providers that do not support it are converted with a fixed configurable rate and the price is flagged as approximate (`docs/03`)

## Q7. [Product manager] Protecting the one-time Ignav allowance

Ignav's 1,000 free requests are a one-time total. Price re-checks and "Book on..." links may also cost requests. How is it protected?

A. Locally, Ignav and SerpApi run against WireMock by default; real calls only when a setting turns them on. The quota guard cuts Ignav off at 90% of the lifetime total and SerpApi at 90% of its monthly 250. "Book on..." uses the link returned with the search, with no extra call
B. As A, plus a daily cap on real calls per provider (configurable, for example 30 a day)
C. Real providers always on; only the 90% cut-offs protect the allowance
D. Not yet defined
X. Other (please specify)

[Answer]: B. As A, plus a daily cap on real calls per provider (configurable, for example 30 a day)

## Q8. [Product manager] Payments before the event queues exist (phase 3)

Queues and consumers arrive in phase 4, so in phase 3 nothing can consume `payment.succeeded` or `payment.failed`. How does the booking learn the payment result?

A. Booking calls payment directly and uses its answer; payment also publishes `payment.*` events to SNS through its own outbox, with no consumers until phase 4
B. Booking calls payment directly and uses its answer; payment events start in phase 4
C. Not yet defined
X. Other (please specify)

[Answer]: B. Booking calls payment directly and uses its answer; payment events start in phase 4

## Consolidated Summary Confirmation

- Functions, API, flows, quality targets, providers and screens stand as listed in Q1.
- A declined test card keeps the hold: the booking returns to "seat held" and the traveler may try another card, up to 3 declined attempts within the 10 minutes; the third decline cancels the booking (reason PAYMENT_FAILED) and releases the seats. This changes the booking states in `docs/05` (decline goes back to seat held until the third attempt).
- Cancelling a confirmed booking releases the seats and marks the simulated payment as refunded; the booking shows "Cancelled, refunded (simulated)".
- Checkout asks, per passenger, for first name, last name and date of birth, and once per booking for a contact email. No document number and no phone (`docs/04` to be updated).
- Up to 9 passengers per search, at least one adult, no more infants than adults; infants sit on an adult's lap with no seat; every other passenger gets a seat on each flight. Holding several seats is all or nothing in one transaction. New phase 3 trim candidate: limit SkyRoute Air bookings to 1 passenger.
- Currencies USD, EUR and COP, chosen by the traveler; a provider that does not support the chosen one is converted at a fixed configurable rate and its price is flagged as approximate.
- Ignav and SerpApi use WireMock locally unless a setting turns real calls on; quota cut-offs at 90% (Ignav lifetime total, SerpApi monthly 250), plus a configurable daily cap on real calls per provider; "Book on..." reuses the link returned with the search.
- In phase 3, booking calls payment directly and uses its answer; payment events start in phase 4. The booking events still go to the SNS topic through the outbox.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

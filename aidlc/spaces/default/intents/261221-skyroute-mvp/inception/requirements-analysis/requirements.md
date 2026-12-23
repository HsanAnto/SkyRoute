# Requirements - SkyRoute MVP (phases 0 to 3)

Sources: the initial request; `ideation/intent-capture/intent-statement.md` (intent statement); `ideation/scope-definition/scope-document.md` (scope document) and `intent-backlog.md`; `ideation/rough-mockups/wireframes.md`; `inception/practices-discovery/team-practices.md` (team practices); `docs/01` to `docs/07`; answers in `requirements-analysis-questions.md` (cited as RA-Q1 to RA-Q8). Earlier stage answers are cited as IC-Q (intent capture), FE-Q (feasibility), SD-Q (scope definition), RM-Q (rough mockups) and PD-Q (practices discovery).

Priority uses MoSCoW: every requirement is **Must** unless marked **Could** (a trim candidate, droppable only by the owner at a phase review when that phase runs more than one week over its estimate; scope document).

## 1. Intent Analysis

- **Goal**: a usable flight comparison and booking product, delivered in four phases that each end with a working demo, built to learn and show real distributed-systems techniques (parallel calls, partial failures, caching, concurrency, sagas, outbox). (intent statement)
- **Type**: greenfield, multi-component (gateway, 6 backend services, frontend), system-wide.
- **Complexity**: complex. The target architecture is kept at full complexity; each phase carries a learning plan (project rule, FE-Q4).
- **Users**: anonymous traveler (search, compare, buy on the provider's site) and registered traveler (book on SkyRoute Air, manage bookings). No administrator view in this intent (IC-Q3).
- **Phase demos** (intent statement):
  - Phase 0: `docker compose up`, the Angular page reaches the stub search through the gateway, one correlation ID visible end to end in Jaeger, CI green.
  - Phase 1: searching BOG to MAD shows real prices.
  - Phase 2: the same route compared across 3 providers; with one provider stopped, search still works.
  - Phase 3: a seat is booked; the same seat from another session gets a conflict.

## 2. Functional Requirements

### FR1 Foundation and walking skeleton (phase 0)

- **FR1.1** The local environment shall start PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, Prometheus, Grafana and Jaeger with one `docker compose up -d` from `infra/docker-compose/`; observability containers are in an optional profile (FE-Q3). Pass: all containers report healthy within 3 minutes on a 16 GB machine. (F0-2)
- **FR1.2** Every backend service shall be created from one service template: hexagonal layout (`domain`, `application`, `adapters`, `config`), Actuator health, OpenTelemetry, JSON logs, Flyway, Testcontainers, ArchUnit rules, profiles `local`, `test`, `aws`. Pass: the template's ArchUnit and health tests run green in CI. (F0-3, team practices)
- **FR1.3** `api-gateway` shall route `/api/v1/**` to the owning service, allow CORS from the frontend origin only, and attach an `X-Correlation-Id` to every request that lacks one. Pass: a request without the header reaches the downstream service with a generated ID; a request from another origin is refused by CORS. (F0-4)
- **FR1.4** The Angular application shall have the layout (header, footer with "Demo project. Test data only. No real tickets or payments."), routing, Angular Material, and an HTTP interceptor that sends an `X-Correlation-Id` on every API call. (F0-5, wireframes)
- **FR1.5** CI shall build and test each service only when its folder changes, run `gitleaks` on every pull request, and run SonarCloud analysis; a failure blocks the merge. (F0-6, PD-Q6)
- **FR1.6** The walking skeleton shall run end to end: the frontend calls `POST /api/v1/searches` through the gateway, a stub `search-service` forwards to a stub `provider-ignav` backed only by WireMock, and the stub offers appear on the page. Pass: one trace in Jaeger shows all four hops with the same correlation ID. (PD-Q2, team practices)

Acceptance (FR1.6):
```
Given the stack is started with docker compose up
When the traveler presses "Search flights" on the phase 0 page
Then the page shows the stub offers returned by WireMock
And Jaeger shows one trace spanning frontend request, api-gateway, search-service and provider-ignav with the same X-Correlation-Id

Given provider-ignav is stopped
When the traveler searches
Then the page shows an error message, not a blank page, and the trace shows the failed hop
```

### FR2 Airport suggestions (phase 1)

- **FR2.1** `GET /api/v1/airports?query=` shall return up to 10 airports whose IATA code, city or name starts with the query (case-insensitive, accent-insensitive), each with code, name, city and country. Queries under 2 characters return an empty list. (F1-2)
- **FR2.2** **Could**: the airport list comes from the OurAirports open dataset (commercial airports with an IATA code). Fallback if trimmed: a static list of at least the 15 SkyRoute Air airports plus the 50 busiest airports in the Americas and Europe. (scope document)

Acceptance (FR2.1):
```
Given the airport data is loaded
When the traveler types "bog"
Then "Bogota (BOG)" is among the suggestions
When the traveler types "x"
Then no suggestions are shown and no error appears
When the traveler types "zzzz"
Then the list shows "No airports match 'zzzz'"
```

### FR3 Flight search (phases 1 and 2)

- **FR3.1** `POST /api/v1/searches` shall validate the request and answer `400` Problem Details naming each invalid field when: origin or destination is not a known IATA code; origin equals destination; departure date is in the past or more than 330 days ahead; return date is before departure date; passengers are outside the rules in FR3.7; cabin is not one of `ECONOMY`, `PREMIUM_ECONOMY`, `BUSINESS`, `FIRST`; currency is not one of `USD`, `EUR`, `COP`. (F1-1, RA-Q5, RA-Q6)
- **FR3.2** The search shall query every active provider in parallel with a timeout of 12.3 seconds for Ignav and 4 seconds for each other provider (corrected 2026-12-22), one retry on a transient error, and a circuit breaker per provider; the total response time is bounded by the slowest provider's timeout. (F2-3, `docs/05`)
- **FR3.3** The response shall carry `status` `COMPLETE` when every active provider answered and `PARTIAL` when at least one failed or was skipped, plus one entry per provider with its status (`OK`, `TIMEOUT`, `ERROR`, `CIRCUIT_OPEN`, `SKIPPED_QUOTA`), offer count, whether it came from cache, and latency. (`docs/04`, F2-9)
- **FR3.4** When at least one provider answers, its offers shall be returned even if others failed. When no provider answers, the response shall be a `503` Problem Details that says no provider could be reached. (protected partial-results behavior, intent statement)
- **FR3.5** Results shall be cached per provider and search parameters for 30 minutes (Ignav, SerpApi); SkyRoute Air results are never cached. Cache TTLs are configuration, not code. (F1-4, `docs/03`)
- **FR3.6** Prices shall be returned in the requested currency. When a provider cannot price in that currency, the price is converted at a fixed configurable rate and the offer is flagged `approximatePrice: true`; the UI shows "approx." next to it. Money is always a decimal string with an ISO 4217 code. (RA-Q6, `docs/03`)
- **FR3.7** Passenger rules: 1 to 9 passengers in total, at least 1 adult, infants no more than adults; children and infants are counted in the 9. (RA-Q5)

Acceptance (FR3.4):
```
Given three providers are active and SkyRoute Air answers with an error
When the traveler searches BOG to MAD
Then the response has status PARTIAL, SkyRoute Air status ERROR, and offers from Ignav and SerpApi
And the response arrives within the gateway's 13.5 seconds

Given every provider times out
When the traveler searches
Then the response is 503 with a Problem Details body and the page shows "We could not reach any flight site right now."
```

### FR4 Provider quota protection (phases 1 and 2)

- **FR4.1** In the `local` and `test` profiles, `provider-ignav` and `provider-serpapi` shall call WireMock by default; real API calls happen only when a per-provider setting enables them. Automated tests never call real APIs. (RA-Q7, project rule)
- **FR4.2** Ignav real calls shall be counted against a lifetime total; at 90% of the configured total (default 1,000) the provider is skipped with status `SKIPPED_QUOTA` until the setting is raised. (RA-Q7, FE-Q2)
- **FR4.3** SerpApi real calls shall be counted per calendar month (UTC); at 90% of the configured monthly limit (default 250) the provider is skipped with `SKIPPED_QUOTA` until the next month. (F2-2, `docs/03`)
- **FR4.4** Each real provider shall have a configurable daily cap on real calls (UTC day); when reached, the provider is skipped with `SKIPPED_QUOTA` until the next day. (RA-Q7)
- **FR4.5** Every real call that was sent counts against the quotas, also when it times out or fails; a call that never reached the provider, cache hits and WireMock calls never count. (`docs/03`, ADR 0007; corrected 2026-12-22, after the phase 1 demo)
- **FR4.6** "Book on..." shall use the booking link returned with the search results when there is one. Otherwise the link is asked for once, when the traveler presses, under the provider's quota. (RA-Q7; corrected in U3)

Acceptance (FR4.2):
```
Given the Ignav lifetime total is 1,000 and 899 real calls are counted
When a search makes one more successful real call
Then the counter is 900 and the next search skips Ignav with status SKIPPED_QUOTA
And the other providers are still queried
```

### FR5 Comparison (phase 2)

- **FR5.1** Offers with the same itinerary fingerprint (operating carrier, flight number and departure date-time of every segment) shall be grouped into one result showing the cheapest price, with every other provider and its price in `alsoAvailableAt`. (F2-4, `docs/03`)
- **FR5.2** The results shall tag one offer each as "Cheapest" (lowest price) and "Fastest" (shortest total duration). Ties are broken by fewer stops, then earlier departure. (F2-5)
- **FR5.3** **Could**: a "Best" tag and default sort by a score combining price, duration and stops; the weights are configuration. Fallback if trimmed: default sort by price. (F2-5, scope document)
- **FR5.4** Every sort order shall be deterministic: equal keys are ordered by departure time, then by offer ID. (corner checklist)

### FR6 Results presentation (phases 1 and 2)

- **FR6.1** Each result card shall show, per slice: airline, departure and arrival times (with "+1" for next-day arrival), duration, number of stops and stop airports; plus the price, tags, and the action ("Book on <site>" or "Select seat"). Round trips show both slices on one card at one price. (F1-6, wireframes)
- **FR6.2** The results page address shall hold the search parameters, so reloading or sharing it repeats the same search. (RM-Q3)
- **FR6.3** Filters (applied without reloading, with the result count updated and announced): stops, airline, departure time window and maximum price. (F2-7)
- **FR6.4** **Could**: secondary filters, including total duration. Fallback if trimmed: core filters in FR6.3 only. (SD-Q3, scope document)
- **FR6.5** Sorting by price, duration and, if FR5.3 is kept, best. (F2-7)
- **FR6.6** A status strip shall show one chip per provider with an icon and a word ("ok", "cached", "quota used up", "error", "timed out"), and a line "Some sites did not answer. Showing results from N of M." when the status is `PARTIAL`. (F2-9, RM-Q5)
- **FR6.7** "Available on N sites" shall expand inside the card to list every site with its price and its own "Book on..." button. (F2-8, RM-Q6)
- **FR6.8** Loading, empty, empty-after-filters, partial and all-failed states shall each show the message and action drawn in the wireframes. (wireframes)

### FR7 Buying on a provider's site (phase 1)

- **FR7.1** "Book on <site>" shall open the provider's link in a new tab and say so in its accessible name. (F1-7)

### FR8 SkyRoute Air, the simulated airline (phases 2 and 3)

- **FR8.1** SkyRoute Air shall offer generated daily schedules across the 15 airports in `docs/03`, answer the internal search contract, and price each flight as base fare per route x load factor x advance-purchase factor. (F2-1)
- **FR8.2** Each flight shall have a seat map from its aircraft type, with seat types (window, aisle, middle, exit row) and a surcharge per seat type. (F3-2, `docs/03`)
- **FR8.3** A chaos mode shall add configurable latency and error rate to SkyRoute Air answers through environment variables. Pass: with error rate 100%, every search shows SkyRoute Air as `ERROR` and still returns the other providers' offers. (F2-6, protected)

### FR9 Accounts and access (phase 3)

- **FR9.1** Travelers shall sign up and sign in through Keycloak (realm `skyroute`) with Authorization Code and PKCE; sign-up asks for name, email and password. (F3-1, F3-7)
- **FR9.2** The gateway shall reject booking and payment calls without a valid JWT with `401`. Search, airports, offers and seat maps stay public. (`docs/02`, RM-Q4)
- **FR9.3** A traveler shall only read or change their own bookings; another user's booking ID answers `404`. (`docs/06`)
- **FR9.4** When the session expires during checkout, the traveler signs in again and returns to checkout with the hold and typed data intact, provided the hold has not expired. (corner checklist)

### FR10 Seat selection and hold (phase 3)

- **FR10.1** The seat map (`GET /api/v1/flights/{flightId}/seats`) shall be readable without signing in and show each seat as free, taken or not available. (RM-Q4)
- **FR10.2** Confirming seats while signed out shall start sign-in; after sign-in the same seats are still selected and the hold is requested at once. (RM-Q4)
- **FR10.3** Holding the seats of a booking (every seated passenger on every flight of the offer) shall be all or nothing in one database transaction; each seat is taken with a single conditional update, so that only one request can win a seat. If any seat is not available, no seat is held and the answer is `409` `seat-unavailable` naming the unavailable seats. (RA-Q5, project rule)
- **FR10.4** A hold lasts 10 minutes. A scheduled job releases expired holds, and the booking moves to `EXPIRED`. A seat with an expired hold can be held again even before the job runs. (`docs/05`)
- **FR10.5** **Could**: SkyRoute Air bookings are limited to 1 passenger (trim fallback for multi-passenger booking). (RA-Q5)

Acceptance (FR10.3):
```
Given seats 14A and 14B on flight SR101 are free
When two travelers each try to hold 14A at the same moment
Then exactly one hold succeeds and the other gets 409 seat-unavailable naming 14A

Given a booking needs 14A and 14B and 14B is taken
When the hold is requested
Then neither seat is held and the answer is 409 naming 14B
```

### FR11 Booking lifecycle (phase 3)

- **FR11.1** A booking shall follow these states: `CREATED` to `SEAT_HELD` (seats held) or `FAILED` (seats unavailable or provider error); `SEAT_HELD` to `PAYMENT_PENDING` (payment started), `EXPIRED` (10 minutes without payment) or `CANCELLED` (by the traveler); `PAYMENT_PENDING` to `CONFIRMED` (payment approved and ticketed), back to `SEAT_HELD` (payment declined, fewer than 3 declined attempts), or `CANCELLED` (third declined attempt, reason `PAYMENT_FAILED`); `CONFIRMED` to `CANCELLED` (by the traveler). This replaces the declined-payment transition in `docs/05`. (RA-Q2)
- **FR11.2** `POST /bookings` and `POST /bookings/{id}/payment` shall require an `Idempotency-Key`; for 24 hours the same key returns the same response, and the same key with a different body returns `422`. A missing key returns `400`. (`docs/05`, project rule)
- **FR11.3** The booking saga shall release held seats whenever a booking ends without confirmation (failed, expired, cancelled), and no step is applied twice when retried. (F3-4)
- **FR11.4** Confirmation shall return a 6-character record locator (PNR) from SkyRoute Air. (F3-2)

### FR12 Simulated payment (phase 3)

- **FR12.1** `payment-service` shall answer by test card: `4242 4242 4242 4242` approved, `4000 0000 0000 0002` declined (insufficient funds), `4000 0000 0000 9995` timeout. Any other number is declined as "not a test card". (`docs/05`)
- **FR12.2** A declined payment shall return the booking to `SEAT_HELD` with the hold still running and the message "The test card was declined. Try another test card." The third declined attempt cancels the booking and releases the seats. (RA-Q2)
- **FR12.3** A payment timeout shall not count as a declined attempt; retrying with the same `Idempotency-Key` never charges twice. (`docs/05`, `docs/06`)
- **FR12.4** Only the card's last four digits and brand shall be stored; the full number and CVC never reach logs, traces or storage. (project rule)
- **FR12.5** In phase 3, `booking-service` shall call `payment-service` directly and decide from its answer; payment events start in phase 4. (RA-Q8)
- **FR12.6** Cancelling a confirmed booking shall mark its simulated payment as refunded; the booking shows "Cancelled, refunded (simulated)". (RA-Q3)

### FR13 Booking events (phase 3)

- **FR13.1** Every booking state change to `SEAT_HELD`, `CONFIRMED`, `CANCELLED` or `EXPIRED` shall insert its event into an outbox table in the same transaction as the change. (F3-6, protected)
- **FR13.2** A publisher shall send outbox events to one SNS topic for booking events on LocalStack within 5 seconds and mark them sent; a failed publish is retried and never lost. No queues or consumers exist in this intent. (SD-Q2)
- **FR13.3** Each event uses the envelope in `docs/04` (event ID, type, version, time, correlation ID, data) and contains no passenger names, emails or birth dates. (`docs/04`, FE-Q6)

Acceptance (FR13.1):
```
Given a booking in PAYMENT_PENDING
When the payment is approved and the booking becomes CONFIRMED
Then the outbox holds exactly one booking.confirmed event for it, written in the same transaction

Given the database transaction that confirms a booking fails
When the change is rolled back
Then no booking.confirmed event exists in the outbox or on the topic
```

### FR14 Checkout and confirmation (phase 3)

- **FR14.1** Checkout shall ask, per passenger, for first name, last name and date of birth, and once per booking for a contact email; nothing else. (RA-Q4)
- **FR14.2** A countdown shall show the time left on the hold, announce "2 minutes left" once, and at zero lock the form with "Your 10 minutes ran out and the seats were released." and a button back to the seat map; typed passenger data is kept. (F3-9, RM-Q8)
- **FR14.3** The Pay button shall be disabled while a payment is in progress; pressing it twice or reloading never pays twice. (`docs/06`)
- **FR14.4** The confirmation page shall show the PNR, flights, seats, passengers and amount paid with the card's last four digits. (F3-10)

### FR15 My bookings (phase 3)

- **FR15.1** "My bookings" shall list the signed-in traveler's bookings newest first, each with PNR (when confirmed), route, date and status as a word; failed bookings are not listed. (F3-10)
- **FR15.2** Cancelling a held or confirmed booking shall ask for confirmation naming the booking and seats, then release the seats (and refund per FR12.6); cancelling an already cancelled booking answers "This booking is already cancelled." (F3-10)
- **FR15.3** **Could**: a delete-my-data action that removes the traveler's passenger details from their bookings. (FE-Q6, scope document)

### FR16 Correlation and observability (all phases)

- **FR16.1** Every HTTP call between services and every event shall carry the request's `X-Correlation-Id`, and every log line includes it. (project rule)
- **FR16.2** Every request shall produce one trace in Jaeger across all services it touches. (`docs/06`)
- **FR16.3** `search-service` shall expose per-provider metrics in Prometheus: latency, status count, cache hits and quota used. (`docs/02`, `docs/06`)

## 3. Non-functional Requirements

| ID | Requirement | Pass/fail check |
| --- | --- | --- |
| NFR1 | Search across the 3 MVP providers answers at p95 in under 5 s one way and under 10 s round trip, also with one provider failing (corrected 2026-12-22: a real round trip takes Ignav about 7.6 s) | k6 run in phase 2 against the Compose stack with SkyRoute Air chaos at 100% errors; p95 < 5 s one way and < 10 s round trip, with WireMock answering Ignav in about 3.6 s one way and 7.6 s round trip |
| NFR2 | A fully cached search answers in under 300 ms at p95 | k6 run with warm cache; p95 < 300 ms |
| NFR3 | A seat hold answers in under 500 ms at p95 | k6 run in phase 3; p95 < 500 ms |
| NFR4 | An outage of any single provider does not prevent searching | Chaos mode and WireMock fault tests: search returns `PARTIAL` with the other providers' offers |
| NFR5 | A seat is never held or booked twice | Testcontainers test: 50 threads hold the same seat, exactly one succeeds (mandatory) |
| NFR6 | Every confirmed booking has its event, and no event exists for an unsaved booking | Integration test with LocalStack SNS |
| NFR7 | Booking and payment retries never create duplicates | API tests reusing the same `Idempotency-Key` |
| NFR8 | Booking endpoints require a valid JWT; travelers only reach their own bookings | Security tests per service |
| NFR9 | No secrets in the repository; provider keys only in environment variables | `gitleaks` in CI passes |
| NFR10 | No critical vulnerabilities in dependencies or images | Dependabot and Trivy report no critical findings |
| NFR11 | Every request is traceable end to end through its correlation ID | Trace visible in Jaeger |
| NFR12 | Coverage: at least 80% line coverage of each service's domain layer and at least 70% of each service as a whole; no blocking SonarCloud issues | JaCoCo and SonarCloud in CI (team practices) |
| NFR13 | Every service starts with `docker compose up` and has its own README | Pull request review |
| NFR14 | The frontend works with the keyboard alone and meets WCAG 2.1 AA contrast; status is never shown by color alone | axe in CI with no serious or critical violations |
| NFR15 | No personal data (names, emails, birth dates) in logs, traces or events | Log and trace inspection test in phase 3 |
| NFR16 | The full phase 3 stack runs on a 16 GB machine | Each Spring Boot container capped at 384 MB heap; stack starts and the demo passes (FE-Q3) |
| NFR17 | Zero spend | No paid provider plan or cloud resource is used (FE-Q2) |

## 4. Constraints

- Tech stack, architecture rules, contract-first, outbox, idempotency, conditional seat update, correlation ID, no floating-point money, no full card numbers, no emojis: as in the project rules and ADRs 0001 to 0006.
- Local only: Docker Compose; no cloud resources in this intent.
- Budget: phases at 1.5, 2.5, 3 and 4.5 weeks (11.5 in total) at 10 to 12 hours a week; trims decided by the owner at a phase review when a phase runs more than one week over (feasibility, scope document).
- Learning plan: every new concept gets a note in `docs/learning/` and a spike before production code (project rule).
- Phase order 0, 1, 2, 3; production code of a phase starts after the previous demo works (team practices).
- `docs/` is brought up to date in one documentation update at the end of Inception, before any code (SD-Q5). That update includes, from this stage: the booking states (FR11.1), the passenger fields without document number or phone (FR14.1, `docs/04`), the currencies (FR3.6), the quota rules (FR4.2 to FR4.4, `docs/03`), the 3-provider speed target (NFR1, `docs/01`), the coverage floors (NFR12, `docs/06`), the settled tools (`docs/06`), the phase 0 stubs (`docs/07`) and the administrator after the MVP (`docs/01`).

## 5. Assumptions

| ID | Assumption | Reason |
| --- | --- | --- |
| A1 | The departure date is limited to 330 days ahead | Common airline booking window; Ignav and SerpApi do not price further out |
| A2 | A provider status chip shows "timed out" separately from "error" | `docs/04` already distinguishes `TIMEOUT` from other errors |
| A3 | After 5 seconds of loading the results page shows "Still waiting for some sites..." | Matches the 5-second search target; no source sets another value |
| A4 | Results are shown 20 at a time with "Show more" | Keeps long lists responsive; no source sets a page size |
| A5 | Seat surcharges are added to the fare shown on the seat map and at checkout; the results card shows the fare without seat surcharges | `docs/03` defines surcharges per seat type; the fare is known before a seat is chosen |
| A6 | The record locator is 6 letters and digits | Airline convention |
| A7 | Offer details for real-provider offers show the data returned with the search, with no re-validation call (asking for a booking link may make one, corrected in U3); re-validation applies to SkyRoute Air offers | Protects the Ignav and SerpApi allowances (RA-Q7) |
| A8 | Keycloak sign-up does not require email verification in this intent | Mailpit exists, but verification adds no value to the demos |
| A9 | Sign-in is a page hosted by Keycloak; its headings and landmarks follow Keycloak's own theme | The page is not built by SkyRoute |
| A10 | Fixed currency rates are set in configuration and changed by hand | No live rate source is in the tech stack |
| A11 | The SNS topic for booking events is created by a LocalStack start-up script | No Terraform in this intent |

## 6. Out of Scope

- Phase 4: SQS queues, consumers and dead-letter queues; payment events; notification emails; Duffel; price alerts; Sandbox label; server-sent events.
- Phase 5: AWS deployment, Terraform, deployment pipeline, CloudWatch and X-Ray, AWS budgets.
- Administrator dashboard; real tickets, payments and refunds; hotels and other travel products; native apps; loyalty programs; ticket changes.
- Searches with more than 2 slices (multi-city).
- Choosing a seat for infants.

## 7. Open Questions

- **Coverage floor**: the framework default for this kind of plan is 80% line coverage of each service; NFR12 sets 70% for each service as a whole (PD-Q4). Build and Test may stop on this and ask the owner to confirm.
- **Event for a declined attempt**: whether returning to `SEAT_HELD` after a declined payment publishes another `booking.seat-held` event is left to functional design; no consumer exists in this intent.

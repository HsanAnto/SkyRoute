# User Stories - SkyRoute MVP

Sources: `inception/requirements-analysis/requirements.md` (FR and NFR IDs in brackets), `inception/practices-discovery/team-practices.md` (testing posture, walking skeleton), `personas.md` (P1 Lucia, anonymous traveler; P2 Andres, registered traveler; P3 Sam, project owner), answers Q1 to Q5 of `user-stories-questions.md`.

Priorities: **Must**, **Could** (trim candidate, owner decides at a phase review), **Won't** (phases 4 and 5). Stories are grouped by phase; each is a thin slice through backend and frontend. Dependencies name only what must exist first; acceptance criteria are written to be automated (API tests, Testcontainers, Playwright, k6).

## Settled defaults (from answers Q3 to Q5 and the requirements review)

- **D1 Search deadline**: a search answers inside the gateway's 13.5 s; Ignav has a 12.3 s budget and each other provider 4 s (corrected 2026-12-22); its single retry happens inside that budget and only after a fast failure (connection refused or HTTP 5xx), never after a timeout. (Q3, review R-01)
- **D2 Payment edge cases**: a payment timeout keeps the booking in `PAYMENT_PENDING` and a retry with the same `Idempotency-Key` never charges twice; a payment started before the hold expired may finish within a 30 s grace; if a seat was taken by someone else in that window, the booking moves to `EXPIRED` and the payment is marked refunded; cancelling is not possible while a payment is in progress. (Q4, review R-02)
- **D3 Passenger ages**: adult 12 or older, child 2 to 11, infant under 2, measured on the date of the last flight in the booking. (Q5, review R-03)
- **D4 All providers skipped for quota**: the search answers `200` with status `PARTIAL`, no offers, and every provider `SKIPPED_QUOTA`; the page says "Flight sites are paused to protect free usage limits. Try again tomorrow." (review R-04)
- **D5 Events on decline**: a declined attempt that returns a booking to `SEAT_HELD` publishes no event; `booking.seat-held` is published only on the first entry into `SEAT_HELD`. (review R-05)
- **D6 SkyRoute Air at hold time**: SkyRoute Air prices in USD and is converted like any provider; when the price changed since the search, the hold answers with the new total and the traveler confirms it before paying; when a seat is gone, the answer is the normal conflict. (review R-06)
- **D7 Cache and load tests**: the cache key holds provider, origin, destination, dates, passenger counts, cabin and currency; a fully cached search is one where every cacheable provider is served from cache and SkyRoute Air answers live; for k6, WireMock answers Ignav in about 3.6 s one way and 7.6 s round trip (corrected 2026-12-22) and SerpApi in 1,000 to 2,000 ms. (review R-07)
- **D8 Small UI rules**: results show 20 cards, then "Show more" adds 20; "Still waiting for some sites..." appears after 2 s of loading; the contact email must contain one "@" and a domain with a dot; passwords follow Keycloak's default policy of at least 8 characters. (review R-08)

---

## Group 1 - Phase 0: Foundation and walking skeleton

### US1.1 Start the whole stack with one command
As Sam (P3), I want to start every infrastructure container and service with one command, so that each demo and each working session starts the same way on my 16 GB laptop.
Priority: Must. Depends on: none. Traces: FR1.1, NFR13, NFR16.

- **AC1.1.1** Given a clean checkout and Docker running, when I run `docker compose up -d` in `infra/docker-compose/`, then PostgreSQL, Redis, Keycloak, LocalStack and Mailpit report healthy within 3 minutes.
- **AC1.1.2** Given the observability profile is not enabled, when the stack starts, then Prometheus, Grafana and Jaeger are not running; with the profile enabled, they start and report healthy.
- **AC1.1.3** Given every service of the current phase runs with `--profile apps`, when I inspect the containers, then no Spring Boot container has a heap above 384 MB and the phase demo still passes.
- **AC1.1.4** Given any service folder, when I open its README, then it says how to start, configure and test that service.

### US1.2 Create services from one template
As Sam (P3), I want every backend service to start from one template with the same layout and checks, so that services stay consistent and rule breaks are caught automatically.
Priority: Must. Depends on: none. Traces: FR1.2.

- **AC1.2.1** Given a service created from the template, when CI runs, then its ArchUnit tests fail if `domain` depends on Spring or on `adapters`.
- **AC1.2.2** Given the service runs, when I call its health endpoint, then it answers `UP` and its logs are JSON lines.
- **AC1.2.3** Given profiles `local`, `test` and `aws`, when the service starts with `test`, then it uses Testcontainers and never an in-memory database.

### US1.3 See one search travel through the system end to end
As Sam (P3), I want the page to reach a stub search through the gateway and see the whole path in one trace, so that I prove the pieces connect before real features go in.
Priority: Must. Depends on: US1.1, US1.2. Traces: FR1.3, FR1.4, FR1.6, FR16.1, FR16.2, NFR11.

- **AC1.3.1** Given the stack is up, when I press "Search flights" on the phase 0 page, then the stub offers from WireMock are shown inside the app layout, whose footer reads "Demo project. Test data only. No real tickets or payments."
- **AC1.3.2** Given that search, when I open Jaeger, then one trace spans the frontend call, `api-gateway`, `search-service` and `provider-ignav`, all with the same `X-Correlation-Id`, and every log line of that request carries it.
- **AC1.3.3** Given a request without `X-Correlation-Id`, when it reaches the gateway, then the gateway adds one and the downstream services receive it.
- **AC1.3.4** Given `provider-ignav` is stopped, when I search, then the page shows an error message (not a blank page) and the trace shows the failed hop.
- **AC1.3.5** Given a request from an origin other than the frontend, when it reaches the gateway, then CORS refuses it.

### US1.4 Trust every change before it merges
As Sam (P3), I want each pull request checked automatically, so that I only merge changes that build, pass their tests and leak no secrets.
Priority: Must. Depends on: US1.2. Traces: FR1.5, NFR9, NFR10, NFR12.

- **AC1.4.1** Given a pull request that changes one service, when CI runs, then only that service's workflow builds and tests, plus `gitleaks`.
- **AC1.4.2** Given a commit containing something that looks like an API key, when CI runs, then `gitleaks` fails and the merge is blocked.
- **AC1.4.3** Given a service whose domain-layer line coverage is below 80% or whose overall coverage is below 70%, when CI runs, then the coverage check fails.
- **AC1.4.4** Given a blocking SonarCloud issue or a critical Trivy or Dependabot finding, when CI runs, then the merge is blocked.

---

## Group 2 - Phase 1: Search with one real provider

### US2.1 Pick airports by typing
As Lucia (P1), I want airport suggestions while I type, so that I choose the right airport without knowing its code.
Priority: Must (full dataset Could). Depends on: US1.3. Traces: FR2.1, FR2.2.

- **AC2.1.1** Given the airport list is loaded, when I type "bog", then "Bogota (BOG)" is among at most 10 suggestions, each with code, name, city and country.
- **AC2.1.2** Given I type "bogota" or "BOGOTÁ", when suggestions load, then the same airport appears (case- and accent-insensitive).
- **AC2.1.3** Given I type one character, when I pause, then no suggestions and no error are shown.
- **AC2.1.4** Given I type "zzzz", when suggestions load, then the list says "No airports match 'zzzz'".
- **AC2.1.5** Given the airport service fails, when I type, then the field says "Airport suggestions unavailable. Type the 3-letter code." and a typed code is still accepted.

### US2.2 Search one-way and round-trip flights
As Lucia (P1), I want to search with my dates, passengers and cabin, so that I see flights that fit my trip.
Priority: Must. Depends on: US2.1. Traces: FR3.1, FR3.7, NFR14.

- **AC2.2.1** Given BOG to MAD, departing in 30 days, returning 14 days later, 1 adult, Economy, USD, when I search, then the results page opens and its address holds every search parameter.
- **AC2.2.2** Given origin equals destination, or return before departure, or departure in the past or more than 330 days ahead, when I submit, then the field in error shows a message and the API answers `400` naming that field.
- **AC2.2.3** Given 10 passengers, or 0 adults, or 2 infants with 1 adult, when I submit, then the passenger panel names the rule broken and nothing is searched.
- **AC2.2.4** Given I use only the keyboard, when I fill and submit the form, then every control is reachable in order with a visible focus, and axe reports no serious or critical issue.

### US2.3 Read results clearly
As Lucia (P1), I want each result to show times, duration, stops, airline and price, so that I can judge flights at a glance.
Priority: Must. Depends on: US2.2. Traces: FR6.1, FR6.2, FR6.8.

- **AC2.3.1** Given a round-trip search, when results show, then each card shows both slices with airline, departure and arrival times ("+1" for next day), duration, stops with stop airports, and one total price.
- **AC2.3.2** Given more than 20 results, when the page loads, then 20 cards show and "Show more" adds the next 20.
- **AC2.3.3** Given results are loading, when 2 s pass, then "Still waiting for some sites..." appears.
- **AC2.3.4** Given no flights for the dates, when results load, then the page says "No flights found for these dates. Try nearby dates or a different airport." with a "Change search" action.
- **AC2.3.5** Given I reload the results page or open its address in a new tab, when it loads, then the same search runs again.

### US2.4 Buy on the provider's site
As Lucia (P1), I want to open the provider's checkout for a flight I like, so that I can buy it there.
Priority: Must. Depends on: US2.3. Traces: FR7.1, FR4.6.

- **AC2.4.1** Given a real-provider offer, when I press "Book on Ignav", then the provider's link, asked for at that moment when the search did not bring it, opens in a new tab and the button's accessible name says it opens a new tab.
- **AC2.4.2** Given that press, when I check the provider call count, then at most one call was made for that offer, reserved under the provider's limits, and pressing again while the search is stored makes none. After a failure, pressing again may make another. (corrected in U3)
- **AC2.4.3** Given an offer with no link and none that can be asked for, when results show, or after a press that found none, then its button is disabled with the text "Link unavailable".

### US2.5 See prices in my currency
As Lucia (P1), I want prices in USD, EUR or COP, so that I compare without converting in my head.
Priority: Must. Depends on: US2.2. Traces: FR3.6.

- **AC2.5.1** Given I choose EUR, when results show, then every price is in EUR with a decimal amount and the code `EUR`.
- **AC2.5.2** Given a provider that cannot price in EUR, when results show, then its prices are converted at the configured rate and labelled "approx.".
- **AC2.5.3** Given a currency other than USD, EUR or COP in the API request, when it is sent, then the API answers `400` naming `currency`.

### US2.6 Keep provider usage free
As Sam (P3), I want real provider calls off by default, counted and capped, so that I never spend the one-time Ignav allowance or SerpApi's monthly searches by accident.
Priority: Must. Depends on: US2.2. Traces: FR4.1, FR4.2, FR4.3, FR4.4, FR4.5, NFR17.

- **AC2.6.1** Given the `local` profile with no setting changed, when I search, then Ignav and SerpApi answers come from WireMock and no real call is counted.
- **AC2.6.2** Given real Ignav calls enabled, a lifetime total of 1,000 and 899 counted, when one more successful real call is made, then the count is 900 and the next search shows Ignav as `SKIPPED_QUOTA`.
- **AC2.6.3** Given SerpApi has used 225 of 250 this month, when a search would call it, then it is skipped with `SKIPPED_QUOTA` until the first day of next month (UTC).
- **AC2.6.4** Given a daily cap of 30 reached for a provider, when another search runs the same UTC day, then that provider is skipped and the others are still queried.
- **AC2.6.5** Given every provider is skipped for quota, when I search, then the answer is `200` with no offers and the page says "Flight sites are paused to protect free usage limits. Try again tomorrow." (D4)

### US2.7 Get repeated searches fast
As Lucia (P1), I want a search I or others just ran to come back quickly, so that changing my mind costs no waiting.
Priority: Must. Depends on: US2.2. Traces: FR3.5, NFR2.

- **AC2.7.1** Given the same search (same route, dates, passengers, cabin and currency) ran less than 30 minutes ago, when I search again, then Ignav and SerpApi answer from cache and their chips say "cached".
- **AC2.7.2** Given the same search with a different currency, when I search, then the cache is not used for it (D7).
- **AC2.7.3** Given a fully cached search, when k6 runs it repeatedly, then p95 is under 300 ms.
- **AC2.7.4** Given any search, when it runs, then SkyRoute Air is always queried live.

---

## Group 3 - Phase 2: Multi-provider comparison

### US3.1 Compare three providers in one search
As Lucia (P1), I want one search to ask Ignav, SerpApi and SkyRoute Air together, so that I see more options without more waiting.
Priority: Must. Depends on: US2.3. Traces: FR3.2, FR8.1.

- **AC3.1.1** Given the three providers are active, when I search BOG to MAD, then results include offers from all three and the answer arrives within the gateway's 13.5 s.
- **AC3.1.2** Given SkyRoute Air, when I search between two of its 15 airports, then it returns flights from its generated schedule priced by base fare x load factor x advance-purchase factor.
- **AC3.1.3** Given a provider fails fast with a server error, when the search runs, then it is retried once within its budget; a provider that times out is not retried (D1).

### US3.2 Keep searching when a provider fails
As Lucia (P1), I want results even when a site is down or slow, so that one failure never leaves me with nothing.
Priority: Must (protected). Depends on: US3.1. Traces: FR3.3, FR3.4, FR6.8, NFR1, NFR4.

- **AC3.2.1** Given SkyRoute Air returns errors, when I search, then the answer has status `PARTIAL`, SkyRoute Air `ERROR`, and offers from Ignav and SerpApi.
- **AC3.2.2** Given a provider takes longer than its budget, when I search, then it is marked `TIMEOUT` and the others' offers arrive within the gateway's 13.5 s.
- **AC3.2.3** Given a provider failed repeatedly, when its circuit breaker opens, then later searches mark it `CIRCUIT_OPEN` without waiting for it.
- **AC3.2.4** Given every provider fails, when I search, then the API answers `503` with Problem Details and the page says "We could not reach any flight site right now." with "Try again".
- **AC3.2.5** Given WireMock latencies from D7 and SkyRoute Air chaos at 100% errors, when k6 runs searches, then p95 is under 5 s one way and under 10 s round trip.

### US3.3 See each flight once with every site's price
As Lucia (P1), I want the same flight from several sites grouped on one card, so that I see the best price and where else it is sold.
Priority: Must. Depends on: US3.1. Traces: FR5.1, FR6.7.

- **AC3.3.1** Given Ignav and SerpApi return the same flights (same carrier, flight numbers and departure times), when results show, then one card shows the cheaper price and "Available on 2 sites".
- **AC3.3.2** Given that card, when I expand "Available on 2 sites", then each site is listed with its price and its own "Book on..." button.
- **AC3.3.3** Given two flights with the same numbers on different dates, when results show, then they are two separate cards.

### US3.4 Spot the cheapest and the fastest
As Lucia (P1), I want the cheapest and fastest flights tagged, so that I find them without sorting.
Priority: Must. Depends on: US3.3. Traces: FR5.2, FR5.4.

- **AC3.4.1** Given results, when they show, then exactly one card is tagged "Cheapest" (lowest price) and one "Fastest" (shortest total duration), as text labels.
- **AC3.4.2** Given two offers tie on price, when tags are set, then the one with fewer stops, then the earlier departure, gets the tag.
- **AC3.4.3** Given equal sort keys, when results are sorted, then their order is the same every time (by departure time, then offer ID).

### US3.5 See the best overall flight
As Lucia (P1), I want a "Best" tag and sort that balance price, duration and stops, so that I see a sensible default choice.
Priority: Could. Depends on: US3.4. Traces: FR5.3.

- **AC3.5.1** Given results, when they show, then one card is tagged "Best" and the default sort is by best score.
- **AC3.5.2** Given the score weights are changed in configuration, when the same search runs, then the order follows the new weights with no code change.
- **AC3.5.3** Given this story is trimmed, when results show, then the default sort is by price and no "Best" option exists.

### US3.6 Narrow the results
As Lucia (P1), I want to filter by stops, airline, departure time and price, so that I only see flights I would take.
Priority: Must. Depends on: US3.3. Traces: FR6.3.

- **AC3.6.1** Given results, when I select "Nonstop" only, then only nonstop cards remain and the count updates and is announced to screen readers.
- **AC3.6.2** Given filters for airline, departure window and maximum price, when I combine them, then only cards matching all of them remain.
- **AC3.6.3** Given filters that match nothing, when applied, then the page says "No flights match your filters." with "Clear all".
- **AC3.6.4** Given a phone-width screen, when I press "Filters", then the filters open in a bottom sheet with "Show N flights".

### US3.7 Filter by total duration and other secondary filters
As Lucia (P1), I want to filter by total duration, so that I skip very long trips.
Priority: Could. Depends on: US3.6. Traces: FR6.4.

- **AC3.7.1** Given results, when I set the maximum duration to 12 hours, then only cards whose every slice is at most 12 hours remain.
- **AC3.7.2** Given this story is trimmed, when results show, then the core filters of US3.6 still work.

### US3.8 Sort the results
As Lucia (P1), I want to sort by price or duration, so that the order matches what matters to me.
Priority: Must. Depends on: US3.3. Traces: FR6.5.

- **AC3.8.1** Given results, when I sort by price, then cards are in ascending price order.
- **AC3.8.2** Given results, when I sort by duration, then cards are in ascending total duration order.
- **AC3.8.3** Given a sort and filters are set, when I press "Show more", then the next cards follow the same sort and filters.

### US3.9 Know which sites answered
As Lucia (P1), I want to see each site's status, so that I know whether I am seeing everything.
Priority: Must (protected). Depends on: US3.2. Traces: FR6.6.

- **AC3.9.1** Given a search, when results show, then one chip per provider shows an icon and a word: "ok", "cached", "quota used up", "error" or "timed out".
- **AC3.9.2** Given a `PARTIAL` result with 2 of 3 providers answering, when results show, then the line "Some sites did not answer. Showing results from 2 of 3." appears.
- **AC3.9.3** Given a screen reader, when results finish loading, then the status line is announced once.

### US3.10 Break SkyRoute Air on purpose
As Sam (P3), I want to add latency and errors to SkyRoute Air through settings, so that I can demonstrate and test the resilience criterion.
Priority: Must (protected). Depends on: US3.1. Traces: FR8.3.

- **AC3.10.1** Given chaos error rate 100%, when I search, then SkyRoute Air shows `ERROR` and the other providers' offers still show.
- **AC3.10.2** Given chaos latency of 5 s, when I search, then SkyRoute Air shows "timed out" and the search waits for it no longer than its 4 s budget.
- **AC3.10.3** Given chaos settings at 0, when I search, then SkyRoute Air behaves normally.

### US3.11 Watch provider health in numbers
As Sam (P3), I want per-provider metrics, so that I can see latency, failures, cache hits and quota use during a demo.
Priority: Must. Depends on: US3.1. Traces: FR16.3.

- **AC3.11.1** Given searches have run, when I open Prometheus, then each provider has latency, status counts by status, cache hits and quota used.
- **AC3.11.2** Given a provider is skipped for quota, when I check the metrics, then its `SKIPPED_QUOTA` count increases.

---

## Group 4 - Phase 3: Booking on SkyRoute Air

### US4.1 Create an account and sign in
As Andres (P2), I want to sign up and sign in, so that I can book and later find my bookings.
Priority: Must. Depends on: US1.3. Traces: FR9.1.

- **AC4.1.1** Given I am signed out, when I sign up with name, email and a password of at least 8 characters, then I am signed in and returned to the page I came from.
- **AC4.1.2** Given a wrong password, when I sign in, then the page says "Email or password is incorrect." and I stay signed out.
- **AC4.1.3** Given I signed in, when the frontend calls the API, then it uses a token obtained with Authorization Code and PKCE.

### US4.2 Browse a seat map before signing in
As Lucia (P1), I want to see the seat map of a SkyRoute Air flight without an account, so that I decide whether to book before signing up.
Priority: Must. Depends on: US3.1. Traces: FR10.1, FR8.2, NFR14.

- **AC4.2.1** Given a SkyRoute Air offer, when I press "Select seat", then the seat map shows each seat as free, taken or not available, with window, aisle, middle and exit-row types and their surcharges.
- **AC4.2.2** Given I am signed out, when I open the seat map, then it loads without asking me to sign in.
- **AC4.2.3** Given I use the keyboard, when I move through the map with the arrow keys, then each seat is announced, for example "Row 14, seat C, window, free", and status is never shown by color alone.
- **AC4.2.4** Given a sold-out flight, when the map loads, then it says "This flight is sold out." with "Back to results".

### US4.3 Hold the seats for everyone travelling
As Andres (P2), I want all chosen seats held together for 10 minutes, so that nobody takes them while I enter details and pay.
Priority: Must (protected concurrency). Depends on: US4.1, US4.2. Traces: FR10.2, FR10.3, FR10.5, NFR3, NFR5.

- **AC4.3.1** Given I chose seats while signed out, when I press "Confirm seats" and sign in, then I return with the same seats selected and the hold is requested at once.
- **AC4.3.2** Given 50 concurrent requests for the same free seat, when they run, then exactly one hold succeeds and 49 get `409 seat-unavailable` (Testcontainers test).
- **AC4.3.3** Given a booking for 2 passengers on a round trip (4 seats) and one seat already taken, when the hold is requested, then no seat is held and the answer is `409` naming the taken seat.
- **AC4.3.4** Given the price changed since the search, when the hold succeeds, then the answer shows the new total and I confirm it before paying (D6).
- **AC4.3.5** Given k6 requesting holds on different seats, when it runs, then p95 is under 500 ms.
- **AC4.3.6** Given the 1-passenger trim (FR10.5) is applied, when I search with more than 1 passenger, then SkyRoute Air offers show "Bookable for 1 passenger only" and cannot be selected.

### US4.4 Enter passenger details
As Andres (P2), I want to enter only the details a booking needs, so that I finish quickly and share as little as possible.
Priority: Must. Depends on: US4.3. Traces: FR14.1.

- **AC4.4.1** Given checkout, when it opens, then each passenger has first name, last name and date of birth, and there is one contact email; nothing else is asked.
- **AC4.4.2** Given a child passenger whose birth date makes them 12 on the date of the last flight, when I continue, then the field says "This birth date does not match a child on the travel date." (D3)
- **AC4.4.3** Given an infant aged 2 on the date of the last flight, when I continue, then the same kind of message names infant.
- **AC4.4.4** Given an email without "@" or without a dotted domain, when I leave the field, then it says "Enter a valid email address." and keeps what I typed.

### US4.5 Pay once with a test card
As Andres (P2), I want to pay with a test card and never be charged twice, so that I can confirm the booking safely.
Priority: Must. Depends on: US4.4. Traces: FR11.1, FR11.2, FR12.1, FR12.4, FR12.5, FR14.3, NFR7.

- **AC4.5.1** Given card `4242 4242 4242 4242`, when I press Pay, then the booking goes `PAYMENT_PENDING` then `CONFIRMED`.
- **AC4.5.2** Given Pay pressed twice or the same request sent twice with one `Idempotency-Key`, when both arrive, then one payment exists and both answers are identical.
- **AC4.5.3** Given the same `Idempotency-Key` with a different body, when sent, then the answer is `422`; without the header it is `400`.
- **AC4.5.4** Given any payment, when I inspect storage, logs and traces, then only the last four digits and the brand appear; never the full number or CVC.
- **AC4.5.5** Given a card number that is not a test card, when I pay, then it is declined with "This is not a test card."

### US4.6 Try another card after a decline
As Andres (P2), I want to retry with another card after a decline, so that one wrong card does not lose my seats.
Priority: Must. Depends on: US4.5. Traces: FR11.1, FR12.2.

- **AC4.6.1** Given card `4000 0000 0000 0002`, when I pay, then the booking returns to `SEAT_HELD`, the hold keeps running, and the page says "The test card was declined. Try another test card."
- **AC4.6.2** Given two declined attempts, when the third is declined, then the booking is `CANCELLED` with reason `PAYMENT_FAILED` and the seats are free again.
- **AC4.6.3** Given a declined attempt, when I check the booking events, then no new `booking.seat-held` event was published (D5).

### US4.7 Survive a slow payment
As Andres (P2), I want a timed-out payment to be safe to retry, so that I am never charged twice or left unsure.
Priority: Must. Depends on: US4.5. Traces: FR12.3.

- **AC4.7.1** Given card `4000 0000 0000 9995`, when I pay, then the booking stays `PAYMENT_PENDING` and the page offers "Try again", which reuses the same `Idempotency-Key`.
- **AC4.7.2** Given a timeout, when I count declined attempts, then it was not counted as one.
- **AC4.7.3** Given a payment in progress, when I look at My bookings, then "Cancel" is disabled for that booking (D2).

### US4.8 Know how long my seats are kept
As Andres (P2), I want a countdown and a clear outcome when time runs out, so that I am never surprised by a lost seat.
Priority: Must. Depends on: US4.3. Traces: FR10.4, FR14.2, FR11.3.

- **AC4.8.1** Given a hold, when checkout shows, then a countdown shows the time left and "2 minutes left" is announced once.
- **AC4.8.2** Given the countdown reaches zero, when it does, then the form locks with "Your 10 minutes ran out and the seats were released." and "Choose seats again"; typed passenger data is kept.
- **AC4.8.3** Given an expired hold, when the expiry job runs, then the booking is `EXPIRED` and its seats are released; another traveler can hold them even before the job runs.
- **AC4.8.4** Given a payment started 10 s before the hold expired, when it is approved within the 30 s grace and the seats are still mine, then the booking is `CONFIRMED`; if a seat was taken meanwhile, the booking is `EXPIRED` and the payment is marked refunded (D2).

### US4.9 Get a booking confirmation
As Andres (P2), I want a confirmation with a booking code, so that I have proof of my booking.
Priority: Must. Depends on: US4.5. Traces: FR11.4, FR14.4.

- **AC4.9.1** Given an approved payment, when the booking is confirmed, then the page shows a 6-character PNR, flights, seats, passengers and the amount paid with the card's last four digits.
- **AC4.9.2** Given I reload the confirmation page or press back, when it loads, then it shows the same booking and no new payment is made.
- **AC4.9.3** Given confirmation takes longer than 5 s, when I wait, then the page says "Payment went through but confirmation is taking longer than usual. Check My bookings in a minute."

### US4.10 See my bookings and only mine
As Andres (P2), I want a list of my bookings, so that I can check them any time, and nobody else can see them.
Priority: Must. Depends on: US4.9. Traces: FR15.1, FR9.2, FR9.3, NFR8.

- **AC4.10.1** Given I have bookings, when I open My bookings, then they are listed newest first with PNR (if confirmed), route, date and a status word; failed bookings are not listed.
- **AC4.10.2** Given another user's booking ID, when I request it, then the answer is `404`.
- **AC4.10.3** Given no token or an invalid token, when a booking or payment endpoint is called, then the gateway answers `401`.
- **AC4.10.4** Given no bookings, when I open the page, then it says "You have no bookings yet." with "Search flights".

### US4.11 Cancel a booking
As Andres (P2), I want to cancel a held or confirmed booking, so that the seats go back and my simulated payment is reversed.
Priority: Must. Depends on: US4.10. Traces: FR15.2, FR12.6, FR11.3.

- **AC4.11.1** Given a confirmed booking, when I press Cancel, then a dialog names the booking and seats and says the action cannot be undone.
- **AC4.11.2** Given I confirm, when the cancellation completes, then the booking shows "Cancelled, refunded (simulated)", the seats are free, and focus returns to the row with the change announced.
- **AC4.11.3** Given a held booking, when I cancel it, then it is `CANCELLED`, the seats are free and no payment exists.
- **AC4.11.4** Given an already cancelled booking, when I try to cancel it again, then I see "This booking is already cancelled." and nothing changes.

### US4.12 Delete my personal data
As Andres (P2), I want to remove my passenger details from my bookings, so that SkyRoute keeps no personal data I do not need it to keep.
Priority: Could. Depends on: US4.10. Traces: FR15.3.

- **AC4.12.1** Given my bookings, when I choose "Delete my data" and confirm, then passenger names and birth dates are removed from them and the bookings show "Passenger data deleted".
- **AC4.12.2** Given this story is trimmed, when I open My bookings, then no delete action is shown.

### US4.13 Keep my checkout when my session expires
As Andres (P2), I want to sign in again without losing my checkout, so that a timeout does not cost me my seats.
Priority: Must. Depends on: US4.4. Traces: FR9.4.

- **AC4.13.1** Given my session expires during checkout with time left on the hold, when I sign in again, then I return to checkout with the same hold and typed data.
- **AC4.13.2** Given the hold expired while I was signing in, when I return, then I see the expired message of AC4.8.2.

### US4.14 Publish every booking event reliably
As Sam (P3), I want every booking change published to the booking-events topic exactly when it is saved, so that later phases can rely on the event stream.
Priority: Must (protected). Depends on: US4.5. Traces: FR13.1, FR13.2, FR13.3, NFR6, NFR15.

- **AC4.14.1** Given a booking becomes `CONFIRMED`, when its transaction commits, then exactly one `booking.confirmed` event is in the outbox and reaches the SNS topic on LocalStack within 5 s.
- **AC4.14.2** Given the confirming transaction rolls back, when I check, then no `booking.confirmed` event exists in the outbox or on the topic.
- **AC4.14.3** Given SNS is unavailable, when the publisher runs, then events stay unsent and are published after SNS returns, none lost.
- **AC4.14.4** Given any published event, when I read it, then it has event ID, type, version, time, correlation ID and data, and contains no passenger names, emails or birth dates.
- **AC4.14.5** Given a full booking run in the phase 3 demo, when I search the logs and traces of every service for the passengers' names, email and birth dates, then none appear.

---

## Won't Have (this intent)

Email notifications, Duffel booking and the Sandbox label, price alerts, server-sent events, AWS deployment, administrator dashboard (phases 4 and 5; `requirements.md` section 6).

## Dependencies (critical path)

US1.1 and US1.2, then US1.3 (walking skeleton), then US2.1 to US2.3, then US3.1 and US3.2, then US4.1 to US4.3 (seat hold), then US4.4 to US4.9, then US4.10 and US4.11. US1.4, US2.4 to US2.7, US3.3 to US3.11 and US4.12 to US4.14 branch off this path.

## INVEST notes

- Every story is a vertical slice with its own demo-able outcome; owner stories (US1.x, US2.6, US3.10, US3.11, US4.14) carry the operating value the travelers' stories depend on.
- Largest stories (US4.3, US4.5) stay single-purpose; edge cases are split into US4.6 to US4.8 and US4.13 so each can be tested alone.
- Could stories (US3.5, US3.7, US4.12, and the 1-passenger fallback in AC4.3.6) can be dropped without breaking any Must story.

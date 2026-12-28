# Business Rules - u7-multi-provider-search

Inputs: `inception/user-stories/stories.md` (US2.7, US3.1 to US3.5, US3.8, US3.9, US3.11, D1, D4, D7), `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `inception/domain-design/components.md`, `functional-design-questions.md` Q1 to Q8.

The rules of U2 and U3 for `search-service` stay in force unless a rule here says that it replaces one. They are cited as "U2 BRx.y" or named in words. "The store" is the service's fast store. "Stand-in" is WireMock answering in place of a provider or of an adapter.

```yaml
rules:
  # Group 1 - asking the providers
  - id: BR1.1
    statement: A search asks every active provider at the same time, each on its own
    category: policy
    applies_to: ProviderProfile, ProviderOutcome
    trigger: valid search
    logic: For each active provider, start its part (stored result, circuit, reservation, call) without waiting for another; a failure of any kind in one part, also an unexpected one, ends as the outcome ERROR of that provider and never changes, delays or cancels the others
    violation: not applicable
    source: FR3.2, FR3.4, NFR4
  - id: BR1.2
    statement: Each provider has its own time limit, and the search ends within 13.1 seconds
    category: constraint
    applies_to: ProviderProfile.timeBudget
    trigger: provider asked
    logic: IF a provider has no complete answer when its budget ends (12.3 s for IGNAV, 4 s for each other) THEN abandon it with outcome TIMEOUT; the budget starts with the first call and covers the retry and its reservation; replaces U2 BR3.1
    violation: outcome TIMEOUT
    source: FR3.2, D1
  - id: BR1.3
    statement: The search gives one answer, when every provider has finished or reached its limit
    category: policy
    applies_to: SearchResult
    trigger: all parts ended
    logic: Assemble and send the answer once; a part that has ended is complete by itself and needs nothing from the others, so that results could later be sent site by site (F4-6)
    violation: not applicable
    source: Q1
  - id: BR1.4
    statement: A fast failure is retried once
    category: policy
    applies_to: ProviderCall
    trigger: first call of a provider failed
    logic: IF no connection was made (refused, address not found, or not connected within the connect limit of 1 s), the connection was lost before the whole answer arrived, or the adapter answered 5xx, AND this happened within retryWindow (2 s) of the start of the call, AND the call was not the trial of an open circuit, AND the circuit is still closed after this failure was counted THEN wait 200 ms and call once more with the time that is left; the wait is part of the provider's budget, and the second reservation is made after it; a 5xx is retried whatever its cause, also when it says that a real call was made (Q5, always retry once); no answer in time on an open connection, a 4xx, a success answer that search-service cannot read, and a provider with no free place are never retried
    violation: the first failure stays the outcome
    source: FR3.2, D1, AC3.1.3
  - id: BR1.5
    statement: The retry is a call of its own for the allowance
    category: constraint
    applies_to: ProviderCall, Reservation
    trigger: retry of a provider with a limit
    logic: Settle the first reservation by what the first call was, then reserve again against every limit; a call that was real, or that was sent and may have been real (timed out, connection lost, failed without saying), stays counted; a call that was simulated or never reached the provider is given back; only a call that failed at the adapter before it was sent to the provider also adds 1 to the failed calls of the day; this is the rule of docs/03 and ADR 0007, and it replaces the give-back of failed calls written in U2 where they differ; IF a limit is reached or the store does not answer THEN do not retry and keep the first outcome (ERROR); each call that was sent counts, so a search can use two calls of an allowance
    violation: no second call
    source: FR4.5, Q5
  - id: BR1.6
    statement: SkyRoute Air is always asked live
    category: policy
    applies_to: ProviderProfile
    trigger: valid search
    logic: SKYROUTE_AIR has no cacheDuration and no limit, so its results are never stored, it needs no reservation, and it is asked also when the store is down
    violation: not applicable
    source: FR3.5, AC2.7.4
  - id: BR1.7
    statement: Until U6 and U5 bring the adapters, stand-ins answer for SkyRoute Air and SerpApi, and never beside real prices
    category: constraint
    applies_to: ProviderProfile.active
    trigger: start of the local stack; owner turns real calls on
    logic: The local stack switches SERPAPI and SKYROUTE_AIR on, each answered by a stand-in through the internal provider contract; the steps for real Ignav calls say to switch both off first, so that no invented price is shown beside a real one
    violation: the README check of the pull request fails
    source: FR4.1, bolt-plan.md B5

  # Group 2 - circuit breaker
  - id: BR2.1
    statement: A provider that keeps failing is left alone for a while
    category: policy
    applies_to: ProviderCircuit
    trigger: a counted call ended
    logic: IF callsObserved (10) calls have been counted AND at least failurePercent (50) of the last 10 failed THEN open the circuit of that provider for openDuration (30 s)
    violation: not applicable
    source: FR3.2, AC3.2.3
  - id: BR2.2
    statement: While the circuit is open the provider is not called
    category: policy
    applies_to: ProviderCircuit, ProviderOutcome
    trigger: search with no stored result for that provider
    logic: IF the circuit is OPEN, or a trial is running for another search, THEN outcome CIRCUIT_OPEN at once, with no reservation and no call; a stored result is looked for first and still answers
    violation: outcome CIRCUIT_OPEN
    source: AC3.2.3
  - id: BR2.3
    statement: After the wait, one search tries the provider
    category: policy
    applies_to: ProviderCircuit
    trigger: first search after openDuration
    logic: Let one call through as the trial, without retry; a search takes the trial in a single step that two searches cannot both make, and gives it up when its trial ends; IF it counts as good (BR2.4) THEN close the circuit and forget the earlier calls; IF it counts as failed THEN open it for openDuration again; IF it ends in any other way (a 4xx, no free place, a limit reached, store down, an unexpected error, a cancelled search) THEN the next search may try; every trial ends in one of these three ways, at the latest when its budget ends, so a circuit never stays in TRIAL by itself; only the trial moves a circuit that is in TRIAL
    violation: not applicable
    source: AC3.2.3
  - id: BR2.4
    statement: Only calls that say something about the provider count
    category: policy
    applies_to: ProviderCircuit.recentCalls
    trigger: a search call ended
    logic: Count each search call when it ends, the first one before its retry is decided; it is failed when it timed out, no connection was made, the connection was lost before the whole answer arrived, the answer was 5xx, could not be read, named another provider or had offers of which none was usable, and good when it gives the outcome OK; a call that started while the circuit was CLOSED and ends when it is not is not counted; do not count a 4xx, an unexpected error of the service itself, a cancelled search, a stored result, SKIPPED_QUOTA, no free place, a store failure, a booking-link lookup or a live check of offer details
    violation: not applicable
    source: FR3.2

  # Group 3 - the answer
  - id: BR3.1
    statement: The status says whether every site answered, and offers of the sites that did are always returned
    category: policy
    applies_to: SearchResult.status
    trigger: all parts ended
    logic: IF every active provider is OK THEN 200 COMPLETE, even with no offers; ELSE IF at least one is OK THEN 200 PARTIAL with its offers; ELSE IF every one is SKIPPED_QUOTA THEN 200 PARTIAL with no offers; ELSE 503. CIRCUIT_OPEN counts as a site that did not answer
    violation: 503 /problems/no-provider-available
    source: FR3.3, FR3.4, D4
  - id: BR3.2
    statement: The answer has one entry for each active provider
    category: policy
    applies_to: ProviderOutcome
    trigger: answer assembly
    logic: Entries come in a fixed order (IGNAV, SERPAPI, SKYROUTE_AIR) with status, fromCache, latency and the number of offers of that provider shown on a card or as another site
    violation: not applicable
    source: FR3.3, AC3.9.1, AC3.9.2
  - id: BR3.3
    statement: Without the store, only providers without a limit are asked
    category: policy
    applies_to: ProviderProfile
    trigger: the store fails or does not answer in time
    logic: A provider with a limit ends as ERROR with no call, as in U2; a provider without one is asked, so the search can answer 200 PARTIAL; IF no provider is OK THEN 503 by BR3.1
    violation: 200 PARTIAL, or 503
    source: FR3.4, FR4.2, NFR4

  # Group 4 - the same flight at several sites
  - id: BR4.1
    statement: Offers with the same flights are one result
    category: policy
    applies_to: Offer.itineraryKey
    trigger: answer assembly
    logic: Group the usable offers whose segments have the same carrier, flight number and local departure date and time (to the minute), in the same order over all slices; C2 fixes one form for every adapter, the carrier as its two-character IATA code in capitals and the flight number as that code followed by the number with no space (IB and IB6588), and zeros at the start of the number are ignored when comparing; a different date, a different number for a shared flight or a different return makes another result
    violation: an offer with a carrier or flight number in another form can still be bought, so it is kept as a result of its own and never grouped; it is logged and counted, so an adapter that writes another form is seen
    source: FR5.1, AC3.3.1, AC3.3.3
  - id: BR4.2
    statement: The card shows the cheapest site
    category: policy
    applies_to: Offer
    trigger: group with more than one offer
    logic: Compare the prices in the requested currency after conversion and rounding; the lowest is the card; at the same price an exact price goes before an approximate one, then the lower offer ID as text
    violation: not applicable
    source: FR5.1, AC3.3.1
  - id: BR4.3
    statement: Every other site of the flight appears once, with what is needed to book there
    category: policy
    applies_to: OtherSite
    trigger: group with more than one offer
    logic: For each other provider in the group add its cheapest offer (ties as in BR4.2) with provider, offer ID, price, whether it is approximate, and its booking link or that the link can be asked for; order by price, then by the fixed order of BR3.2; further offers of a provider already shown for that flight are left out and counted
    violation: not applicable
    source: FR5.1, AC3.3.2

  # Group 5 - tags and order
  - id: BR5.1
    statement: One offer is tagged cheapest
    category: calculation
    applies_to: SearchTags.cheapest
    trigger: answer with offers
    logic: The lowest shown price; ties by fewer stops over all slices, then the earlier departure of the first segment, then the offer ID as text
    violation: not applicable
    source: FR5.2, AC3.4.1, AC3.4.2
  - id: BR5.2
    statement: One offer is tagged fastest
    category: calculation
    applies_to: SearchTags.fastest
    trigger: answer with offers
    logic: The lowest sum of the durations of all slices; ties by fewer stops, then the earlier departure, then the offer ID as text
    violation: not applicable
    source: FR5.2, AC3.4.1
  - id: BR5.3
    statement: The best score weighs price, duration and stops against the best value of each in the same answer
    category: calculation
    applies_to: Offer, BestWeights
    trigger: answer with offers
    logic: score = price weight x price / lowest price + duration weight x total duration / shortest total duration + stops weight x (1 + stops) / (1 + fewest stops); lower is better; decimal arithmetic, each quotient rounded half-even to 6 decimals; the weights are configuration (60, 30, 10)
    violation: not applicable
    source: FR5.3, AC3.5.2
  - id: BR5.4
    statement: Offers come best first, always in the same order
    category: policy
    applies_to: SearchResult.offers
    trigger: answer assembly
    logic: Order by score, then the local departure of the first segment, then the offer ID as text; the first offer is tagged best; the order never depends on which provider answered first; replaces the order by price of U2
    violation: not applicable
    source: FR5.3, FR5.4, AC3.4.3, AC3.5.1
  - id: BR5.5
    statement: An answer without offers has no tags
    category: policy
    applies_to: SearchResult.tags
    trigger: answer assembly
    logic: IF there are no offers THEN tags is absent; IF there is one offer THEN it has the three tags
    violation: not applicable
    source: FR5.2

  # Group 6 - calls already used (F2-10)
  - id: BR6.1
    statement: Calls already used are part of the lifetime count everywhere
    category: calculation
    applies_to: ProviderProfile.callsAlreadyUsed, UsageCounter
    trigger: reservation; measurement
    logic: lifetime used = lifetime counter + callsAlreadyUsed; the check of the 90 percent cut-off, the measurement of calls used and the README use this sum; the setting is never written into the counter and does not touch the monthly, daily or failed-call counts
    violation: outcome SKIPPED_QUOTA when the sum has reached the cut-off
    source: FR4.2, F2-10, Q2
  - id: BR6.2
    statement: A wrong provider, breaker or weight setting stops the start
    category: validation
    applies_to: ProviderProfile, BreakerSettings, BestWeights
    trigger: service start
    logic: IF callsAlreadyUsed is not a whole number of 0 or more, OR the weights do not add up to 100, OR an active provider has no address, OR no provider is active, OR any other limit of entities.md is broken THEN stop; a callsAlreadyUsed at or over the cut-off is valid, and is logged as a warning that the provider will be skipped
    violation: start-up fails with a message naming the setting and the expected form
    source: F2-10, U2 BR1.4

  # Group 7 - measurements
  - id: BR7.1
    statement: Every provider is measured, and the three can be compared on one dashboard
    category: policy
    applies_to: ProviderOutcome, ProviderCircuit, UsageCounter
    trigger: every outcome, before the answer is sent
    logic: Record for each provider the latency, the count of each status (CIRCUIT_OPEN and SKIPPED_QUOTA included), cache hits and misses, retries, the state of the circuit, and the calls used and cut-off of each limit
    violation: not applicable
    source: FR16.3, AC3.11.1, AC3.11.2
  - id: BR7.2
    statement: search-service tells the gateway what kind of search it answered
    category: policy
    applies_to: SearchSummary
    trigger: answer to a valid search, 200 or 503
    logic: Add the response header X-Search-Summary with exactly one of four values, ONE_WAY;LIVE, ONE_WAY;STORED, ROUND_TRIP;LIVE or ROUND_TRIP;STORED; a return date makes it a round trip; it is STORED only when at least one active provider can be stored and every such provider answered from the store; SkyRoute Air is always live and does not count
    violation: not applicable
    source: F2-11, Q4, D7
  - id: BR7.3
    statement: The gateway measures each search from end to end and removes the header
    category: policy
    applies_to: SearchTime
    trigger: answer of POST /searches leaves the gateway
    logic: Record the time by trip type, source and whether it was answered; remove the header from every answer, whatever its value; an answer with a 4xx status is not a search and is not recorded; the dashboard shows live and stored answers apart, next to Ignav's own time and the count of each provider status
    violation: not applicable
    source: F2-11, Q3, Q4
  - id: BR7.4
    statement: A search without a readable header is counted as unknown
    category: policy
    applies_to: SearchTime
    trigger: no answer from search-service, or a header that is missing or not one of the four values of BR7.2
    logic: Record it with trip type UNKNOWN and source UNKNOWN, never drop it; this covers the gateway's own 503 and 504, and a search whose browser left before the answer, which is recorded as not answered with the time until it left; the targets on the dashboard use answered searches of a known type only, and the unknown ones are shown beside them
    violation: not applicable
    source: Q4

  # Group 8 - details of a live offer
  - id: BR8.1
    statement: The details of an offer that is never stored are asked live
    category: policy
    applies_to: Offer
    trigger: GET /offers/{offerId} for SKYROUTE_AIR
    logic: Ask its adapter for the offer with the same passenger counts, one call within its budget of 4 s, no retry; price the answer in the requested currency with the price rules of U2; the store is not used
    violation: see BR8.2
    source: FR3.5, A7, U2 Q2
  - id: BR8.2
    statement: Each failure of the live check has its own answer
    category: policy
    applies_to: Offer
    trigger: live check failed
    logic: IF the adapter answers 410 THEN 410 /problems/offer-unavailable; IF it fails, times out or its answer cannot be used THEN 503 /problems/no-provider-available; IF SKYROUTE_AIR is not active, or its offer ID has anything but letters, digits, - and _, THEN 404 /problems/not-found with no call (U2 BR7.3)
    violation: 410, 503 or 404
    source: U2 Q2, C1, C2

  # Group 9 - load test
  - id: BR9.1
    statement: The load test proves the three targets with 10 travelers at once
    category: constraint
    applies_to: SearchTime
    trigger: complete load test
    logic: At least 200 new searches for each trip type, first with every provider working and then with SkyRoute Air failing every call, with simulated times of 3.6 s (one way) and 7.6 s (round trip) for Ignav and 1 to 2 s for SerpApi; 95 percent end under 5 s one way and under 10 s round trip; at least 500 stored searches by the same 10 travelers, with SkyRoute Air live, end under 300 ms at 95 percent; searches made to warm up are not counted; each run takes routes and dates that no run of the last 30 minutes used, so that its searches are new
    violation: the run fails and names the target
    source: NFR1, NFR2, AC2.7.3, AC3.2.5, Q6
  - id: BR9.2
    statement: A fast answer that skipped work never helps a target
    category: constraint
    applies_to: SearchResult
    trigger: each search of the load test
    logic: Every search of a new-search run must be 200 with Ignav and SerpApi OK and not from cache; every stored search must be 200 with Ignav and SerpApi OK from cache; SkyRoute Air must be OK and not from cache in every search, stored ones included, except in the run where it fails, where it must be ERROR or CIRCUIT_OPEN in every search; every answer must have offers, with at least one flight sold by both Ignav and SerpApi, whose stand-ins return some of the same flights for every route and date of the test; SkyRoute Air sells only its own flights, so nothing is asked of its grouping; before a run that needs SkyRoute Air, uncounted searches are made until its circuit is closed and it answers OK, for at most 60 s; one search that breaks this fails the run
    violation: the run fails and shows the search and its correlation ID
    source: Q6
  - id: BR9.3
    statement: 70 rounds of 20 new searches at once look for the failure seen in U2
    category: constraint
    applies_to: SearchResult
    trigger: complete load test
    logic: Each round starts 20 different one-way searches together; IF any is not 200 with Ignav OK, OR the latency of Ignav in the answer is more than 1 s over its simulated time THEN the run fails; for a failed round the times of the gateway, search-service, the adapter and the stand-in are kept
    violation: the run fails and names the round
    source: Q7
  - id: BR9.4
    statement: A short version runs on pull requests and the complete one before the merge of U7
    category: policy
    applies_to: load test
    trigger: pull request that starts the stack; before merging U7, and after U6 and U5
    logic: The short version takes about 2 minutes, with 10 travelers, the same targets and the checks of BR9.2 - 200 stored searches first, then 100 new one-way searches (about 40 s) and 100 new round-trip searches (about 80 s) with SkyRoute Air failing, and one round of BR9.3; the complete one runs locally on a stack of its own with empty data, beside which the normal stack must be stopped, and its result is recorded; a target is never lowered to make a run pass
    violation: the pull request is blocked
    source: Q8
  - id: BR9.5
    statement: The load test never uses a real provider or an allowance
    category: constraint
    applies_to: load test
    trigger: start of any run
    logic: IF real calls are on for any provider that has them (Ignav now, SerpApi from U5), or this cannot be told THEN stop before the first search; the runs keep at most 20 calls to a provider with a limit at once, and simulated calls are given back; IF the calls already counted today leave room for fewer than 20 under the daily cap of 30, or a lifetime, monthly or failed-call limit leaves no such room, THEN stop before the first search and name the provider and the limit; the counters are never cleared for a run
    violation: the run does not start
    source: FR4.1, NFR17

  # Group 10 - service operation
  - id: BR10.1
    statement: Both services stay within the memory limit agreed for every service
    category: constraint
    applies_to: SearchService, ApiGateway
    trigger: complete load test
    logic: IF the load test runs with three providers THEN the heap of each service stays within 384 MB, with no out-of-memory error and no restart
    violation: the run fails and names the service
    source: NFR16, AC1.1.3
  - id: BR10.2
    statement: The READMEs cover the new settings and owner tasks
    category: policy
    applies_to: SearchService, ApiGateway
    trigger: pull request
    logic: IF a README lacks the settings of this Unit, how to run the load test, how to set callsAlreadyUsed, or the order of the steps for real Ignav calls (BR1.7) THEN the definition of done is not met
    violation: the pull request checklist is not complete
    source: NFR13, AC1.1.4
```

## Summary

| Group | Rules | What they settle |
| --- | --- | --- |
| 1 Asking the providers | BR1.1 to BR1.7 | All at once and apart, time limits, one answer, retry and its allowance, SkyRoute Air live, stand-ins |
| 2 Circuit breaker | BR2.1 to BR2.4 | When a provider is left alone, for how long, how it comes back, what counts |
| 3 Answer | BR3.1 to BR3.3 | Status, one entry for each provider, store down |
| 4 Same flight | BR4.1 to BR4.3 | What is the same flight, the card, the other sites |
| 5 Tags and order | BR5.1 to BR5.5 | Cheapest, fastest, best, default order |
| 6 Calls already used | BR6.1, BR6.2 | The sum used everywhere, settings checked at start |
| 7 Measurements | BR7.1 to BR7.4 | Providers compared, whole search time at the gateway |
| 8 Live details | BR8.1, BR8.2 | Offer details of SkyRoute Air |
| 9 Load test | BR9.1 to BR9.5 | Targets, valid searches, the rare failure, where it runs, never real |
| 10 Operation | BR10.1, BR10.2 | Memory, READMEs |

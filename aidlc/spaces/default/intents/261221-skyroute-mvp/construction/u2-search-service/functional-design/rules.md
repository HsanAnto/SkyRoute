# Business Rules - u2-search-service

Inputs: `inception/user-stories/stories.md` (US2.1, US2.2, US2.3, US2.5, US2.6, US2.7, D1, D4, D7), `inception/requirements-analysis/requirements.md`, `inception/contract-design/contract-summary.md` (C1, C2, C7, C8), `inception/domain-design/components.md`, `functional-design-questions.md` Q1 to Q4.

"The store" is the service's fast store, which holds stored results and usage counters. "Simulated" means the adapter answered from its stand-in and not from the real provider.

```yaml
rules:
  # Group 1 - airports
  - id: BR1.1
    statement: Suggestions are airports whose IATA code, city or name starts with the query, ignoring case and accents
    category: policy
    applies_to: Airport
    trigger: GET /airports
    logic: IF the trimmed query has 2 to 60 characters THEN return the airports whose code, city or name starts with it, compared without case and accents
    violation: not applicable; no match returns an empty list with 200
    source: FR2.1
  - id: BR1.2
    statement: At most 10 suggestions are returned, in a fixed order
    category: policy
    applies_to: Airport
    trigger: GET /airports
    logic: Order by match (exact code, then code prefix, then city prefix, then name prefix), then by size (large first), then by city, then by code; return the first 10; an airport matching in several ways appears once, at its best match
    violation: not applicable
    source: FR2.1
  - id: BR1.3
    statement: A query shorter than 2 characters after trimming returns an empty list, not an error
    category: validation
    applies_to: Airport
    trigger: GET /airports
    logic: IF the trimmed query has 0 or 1 characters THEN answer 200 with an empty list; IF the query parameter is missing or longer than 60 characters THEN answer 400
    violation: 400 /problems/validation naming query
    source: FR2.1
  - id: BR1.4
    statement: The service does not start without a usable airport list and usable exchange rates
    category: constraint
    applies_to: Airport, ExchangeRates
    trigger: service start
    logic: IF the airport list is missing, unreadable or empty, OR the rate file is missing, breaks the C7 schema or has a rate that is not greater than 0, OR a provider limit is not a positive number THEN stop
    violation: start-up fails with a message naming the file or setting and the expected form
    source: FR2.2, FR3.6

  # Group 2 - request validation
  - id: BR2.1
    statement: Every invalid field is reported in one answer, and no provider is called and nothing is counted
    category: validation
    applies_to: SearchRequest
    trigger: POST /searches
    logic: IF any rule of BR2.2 to BR2.6 fails THEN answer 400 with one entry in errors per broken rule; a missing required field, or a value of the wrong type or format (text for a count, an impossible date), is reported under its own name in the same way; only a body that is not a JSON object answers 400 with no field entries
    violation: 400 /problems/validation
    source: FR3.1
  - id: BR2.2
    statement: Origin and destination are different known airports
    category: validation
    applies_to: SearchRequest.origin, SearchRequest.destination
    trigger: POST /searches
    logic: IF a code is not three uppercase letters or is not in the airport list THEN that field is invalid; IF both are valid and equal THEN destination is invalid
    violation: 400 naming origin or destination
    source: FR3.1
  - id: BR2.3
    statement: The departure date is from today anywhere on Earth to 330 days ahead
    category: validation
    applies_to: SearchRequest.departureDate
    trigger: POST /searches
    logic: Valid when it is on or after the current date at UTC-12 AND on or before the current UTC date plus 330 days, both ends included
    violation: 400 naming departureDate
    source: FR3.1, Q1
  - id: BR2.4
    statement: The return date, when present, is on or after the departure date
    category: validation
    applies_to: SearchRequest.returnDate
    trigger: POST /searches
    logic: IF returnDate is present AND earlier than departureDate THEN invalid; the same day is valid; there is no upper limit of its own
    violation: 400 naming returnDate
    source: FR3.1
  - id: BR2.5
    statement: There are 1 to 9 passengers, at least one adult, and no more infants than adults
    category: validation
    applies_to: Passengers
    trigger: POST /searches, GET /offers/{offerId}
    logic: IF adults is under 1 THEN passengers.adults is invalid; IF infants is greater than adults THEN passengers.infants is invalid; IF the total is over 9 THEN passengers is invalid; missing children or infants count as 0; negative counts are invalid
    violation: 400 naming the field; on GET /offers/{offerId} the field is the query parameter
    source: FR3.7
  - id: BR2.6
    statement: Cabin and currency are from the fixed lists
    category: validation
    applies_to: SearchRequest.cabin, SearchRequest.currency
    trigger: POST /searches, GET /offers/{offerId} (currency only)
    logic: IF cabin is not ECONOMY, PREMIUM_ECONOMY, BUSINESS or FIRST THEN cabin is invalid; IF currency is not USD, EUR or COP THEN currency is invalid
    violation: 400 naming cabin or currency
    source: FR3.1

  # Group 3 - calling the provider and building the answer
  - id: BR3.1
    statement: A provider has 3 seconds to answer, and is called at most once per search
    category: constraint
    applies_to: provider call
    trigger: cache miss with a reservation, or an unmetered provider
    logic: IF no complete answer arrives within the time budget THEN abandon the call with outcome TIMEOUT; no retry and no circuit breaker in this Unit
    violation: outcome TIMEOUT
    source: FR3.2, D1, project correction on phase 2 resilience
  - id: BR3.2
    statement: Any other provider failure is an ERROR
    category: policy
    applies_to: ProviderOutcome
    trigger: provider call
    logic: IF the connection fails, OR the answer is not a success, OR the body cannot be read as C2, OR it names another provider, OR it has offers and none is usable THEN outcome ERROR; the reason is logged and never sent to the browser
    violation: outcome ERROR
    source: FR3.3, C2
  - id: BR3.3
    statement: One bad offer does not discard the good ones
    category: policy
    applies_to: ProviderOffer
    trigger: provider answer received
    logic: IF an offer lacks a required field, breaks any other constraint of ProviderOffer, Slice or Segment (for example a price of 0 or less, an ID over 256 characters, more than 2 slices, no segments, an unknown booking type, an unreadable local time), has a currency without a rate, or repeats a providerOfferId already seen THEN leave it out, log the reason and count it; a booking link that is not a secure web address is removed and the offer is kept
    violation: the offer is left out
    source: FR3.6, FR4.6, C2
  - id: BR3.4
    statement: The search status follows the provider outcomes
    category: policy
    applies_to: SearchResult.status
    trigger: all outcomes known
    logic: IF every active provider is OK THEN 200 COMPLETE, even with no offers; ELSE IF at least one is OK THEN 200 PARTIAL; ELSE IF every one is SKIPPED_QUOTA THEN 200 PARTIAL with no offers; ELSE 503
    violation: 503 /problems/no-provider-available
    source: FR3.3, FR3.4, D4
  - id: BR3.5
    statement: Offers are ordered by shown price, then departure, then offer ID
    category: policy
    applies_to: SearchResult.offers
    trigger: answer assembly
    logic: Compare the price in the requested currency after rounding, then the local departure of the first segment, then the offer ID as text; the same input always gives the same order
    violation: not applicable
    source: FR5.4
  - id: BR3.6
    statement: The answer lists every active provider with status, offer count, cache origin and latency
    category: policy
    applies_to: ProviderOutcome
    trigger: answer assembly
    logic: One entry per active provider; fromCache is always present; offers counts what is returned for that provider; fields filled in phase 2 (tags, alsoAvailableAt) are absent
    violation: not applicable
    source: FR3.3
  - id: BR3.7
    statement: The correlation ID goes with every provider call and every log line of the search
    category: policy
    applies_to: provider call, logs
    trigger: any request
    logic: Send the request's X-Correlation-Id to the adapter and include it in every log line, answer and problem
    violation: not applicable
    source: FR16.1, C8
  - id: BR3.8
    statement: Each provider's latency, outcomes, cache hits and usage are measured, for failed searches too
    category: policy
    applies_to: ProviderOutcome, UsageCounter
    trigger: every outcome, before the answer is sent
    logic: Record per provider the latency, the count of each status, the cache hits and misses, the offers left out, and the calls used and cut-off of each limit; U7 adds the comparison across providers, the dashboard and the circuit breaker state
    violation: not applicable
    source: FR16.3

  # Group 4 - stored results
  - id: BR4.1
    statement: A stored result younger than its duration answers the search with no provider call and no quota use
    category: policy
    applies_to: StoredResult
    trigger: valid search
    logic: IF the provider has a cacheDuration AND an unexpired, readable entry exists for the exact SearchKey THEN use it with outcome OK and fromCache true; this is checked before the quota, so it also answers when the quota is used up
    violation: not applicable
    source: FR3.5, FR4.5
  - id: BR4.2
    statement: Two searches share a stored result only when every parameter is equal, currency included
    category: policy
    applies_to: SearchKey
    trigger: valid search
    logic: IF provider, origin, destination, dates, each passenger count, cabin or currency differs THEN it is another key
    violation: not applicable
    source: FR3.5, D7
  - id: BR4.3
    statement: Only a successful answer is stored, for 30 minutes from the moment it is stored
    category: policy
    applies_to: StoredResult
    trigger: provider outcome OK
    logic: IF the outcome is OK and the provider has a cacheDuration THEN store its usable offers in their own currency, also when the provider returned no flights; TIMEOUT, ERROR and SKIPPED_QUOTA are never stored; reading an entry does not extend it
    violation: not applicable
    source: FR3.5
  - id: BR4.4
    statement: A provider without a cache duration is always asked live
    category: policy
    applies_to: ProviderProfile
    trigger: valid search
    logic: IF cacheDuration is absent THEN neither read nor write a StoredResult
    violation: not applicable
    source: FR3.5
  - id: BR4.5
    statement: Failing to store a result does not fail the search
    category: policy
    applies_to: StoredResult
    trigger: store fails after the provider answered
    logic: IF the write fails THEN return the offers, log it and count it; offer details for them answer 410 until the search is run again
    violation: not applicable
    source: FR3.4, Q4

  # Group 5 - quota
  - id: BR5.1
    statement: One call is reserved against every limit of a provider before calling it, in a single step that cannot be interleaved
    category: constraint
    applies_to: UsageCounter, Reservation
    trigger: metered provider, no stored result
    logic: IF for every limit used is under the cut-off AND the failed-call limit is not reached (BR5.7) THEN add 1 to every limit of successful calls; ELSE change none; two searches can never both take the last call
    violation: outcome SKIPPED_QUOTA; the provider is not called
    source: FR4.2, FR4.3, FR4.4, Q3
  - id: BR5.2
    statement: The cut-off is 90 percent of the lifetime total and of the monthly limit, and the full daily cap
    category: calculation
    applies_to: ProviderProfile
    trigger: reservation
    logic: Lifetime and month cut-off is the limit times cutOffPercent divided by 100, rounded down (1000 gives 900, 250 gives 225); the day cut-off is dailyCap (30)
    violation: not applicable
    source: FR4.2, FR4.3, FR4.4
  - id: BR5.3
    statement: Months and days are UTC, and a new period starts at zero
    category: policy
    applies_to: UsageCounter.period
    trigger: reservation
    logic: The month and day are read once, in UTC, when reserving; a missing counter counts as 0; the lifetime counter has no period and resumes only when its total is raised
    violation: not applicable
    source: FR4.2, FR4.3, FR4.4
  - id: BR5.4
    statement: A reservation is kept only for a successful real call
    category: policy
    applies_to: Reservation
    trigger: provider call finished
    logic: IF the adapter answered with success and said the call was real THEN keep it, even when no offer is usable; IF it said the call was simulated, OR the call failed or timed out THEN give it back; IF a success answer does not say which it was THEN keep it, because it may have been real
    violation: not applicable
    source: FR4.5, Q3
  - id: BR5.5
    statement: Giving a reservation back changes the same periods that were increased, once, and never below zero
    category: constraint
    applies_to: Reservation, UsageCounter
    trigger: reservation given back
    logic: Subtract 1 from exactly the periods in the reservation, also when midnight or the month end passed in between
    violation: IF giving back fails or the service stops first THEN the call stays counted; it is logged when possible
    source: FR4.5, Q3
  - id: BR5.6
    statement: Without the store, a provider with a quota is not called
    category: policy
    applies_to: ProviderProfile
    trigger: the store fails or does not answer in 200 ms while reading or reserving
    logic: IF the provider is metered AND the reservation cannot be made THEN outcome ERROR with no call; a failed read alone counts as a cache miss and the reservation is still tried
    violation: with one provider, 503 /problems/no-provider-available (BR3.4)
    source: FR4.2, NFR17, Q4
  - id: BR5.7
    statement: At most a fixed number of calls per provider may fail in one UTC day, because a failed call may still have been charged
    category: constraint
    applies_to: UsageCounter, ProviderProfile.failedCallCap
    trigger: provider call failed; reservation
    logic: IF a call timed out, got an error answer, or was abandoned as too large THEN give its reservation back and add 1 to the day's FAILED counter in the same step, never given back; a request that never left (connection refused, address not found, or no connection within the connect limit), or an outcome with no call, is not counted; IF the day's FAILED counter has reached failedCallCap (30) THEN the provider is not called until the next UTC day
    violation: outcome SKIPPED_QUOTA; calls already running when the limit is reached may pass it by their own number, which the daily cap keeps under 30
    source: NFR17, NFR Design Q1

  # Group 6 - prices
  - id: BR6.1
    statement: Every returned price is in the requested currency
    category: calculation
    applies_to: Offer.price
    trigger: answer assembly
    logic: IF the provider's currency equals the requested one THEN keep the amount; ELSE multiply by the rate of the requested currency, then divide once by the rate of the provider's currency, rounding in that division by BR6.3
    violation: not applicable
    source: FR3.6
  - id: BR6.2
    statement: A converted price is marked approximate, and no other price is
    category: policy
    applies_to: Offer.approximatePrice
    trigger: answer assembly
    logic: approximatePrice is true when the provider's currency differs from the requested one, else false; it is always present
    violation: not applicable
    source: FR3.6
  - id: BR6.3
    statement: Prices are rounded once, at the end, half-even to the currency's decimals
    category: calculation
    applies_to: Money
    trigger: answer assembly
    logic: USD and EUR use 2 decimals, COP 0; the multiplication is exact and the only rounding is the final division (or the final amount when nothing is converted); decimal arithmetic only
    violation: not applicable
    source: FR3.6, C7

  # Group 7 - offer details
  - id: BR7.1
    statement: Offer details of a stored provider come from the stored search, with no provider call
    category: policy
    applies_to: Offer
    trigger: GET /offers/{offerId}
    logic: IF the ID names an active provider whose results are stored THEN read the StoredResult by its fingerprint and return the offer priced in the requested currency by BR6.1 to BR6.3
    violation: see BR7.2 and BR7.3
    source: A7, Q2
  - id: BR7.2
    statement: An offer that is no longer stored is gone
    category: policy
    applies_to: Offer
    trigger: GET /offers/{offerId}
    logic: IF the StoredResult is absent or expired, OR does not hold that offer, OR its passengers differ from the ones asked for THEN gone
    violation: 410 /problems/offer-unavailable
    source: Q2
  - id: BR7.3
    statement: Text that is not an offer ID is not found
    category: validation
    applies_to: OfferId
    trigger: GET /offers/{offerId}
    logic: IF the ID cannot be read, is over 512 characters, OR names a provider that is unknown or not active THEN not found; the text is not written to the logs
    violation: 404 /problems/not-found
    source: Q2, C1
  - id: BR7.4
    statement: Offer details are unavailable while the store is down
    category: policy
    applies_to: Offer
    trigger: GET /offers/{offerId}
    logic: IF the store fails or does not answer in 200 ms THEN unavailable; it is never reported as gone
    violation: 503 /problems/service-unavailable
    source: Q4

  # Group 8 - service operation
  - id: BR8.1
    statement: The service runs within the memory limit agreed for every service
    category: constraint
    applies_to: SearchService
    trigger: service start
    logic: IF the service starts THEN its maximum heap is capped at 384 MB, with the airport list loaded, and the phase 1 demo passes
    violation: the stack check fails and names the service
    source: NFR16
  - id: BR8.2
    statement: The service README says how to start, configure and test it, and covers the owner tasks
    category: policy
    applies_to: SearchService
    trigger: pull request
    logic: IF the README lacks start, configuration, tests or the owner tasks of WF5 THEN the definition of done is not met
    violation: the pull request checklist is not complete
    source: NFR13
```

## Summary

| Group | Rules | What they settle |
| --- | --- | --- |
| 1 Airports | BR1.1 to BR1.4 | Matching, order, short queries, start-up checks |
| 2 Validation | BR2.1 to BR2.6 | Airports, dates, passengers, cabin, currency; all errors in one answer |
| 3 Provider and answer | BR3.1 to BR3.8 | Time limit, failures, bad offers, status, order, correlation, measurements |
| 4 Stored results | BR4.1 to BR4.5 | When a stored result answers, what is stored and for how long |
| 5 Quota | BR5.1 to BR5.7 | Reserve, cut-offs, periods, keep or give back, store down, failed calls |
| 6 Prices | BR6.1 to BR6.3 | Conversion, approximate mark, rounding |
| 7 Offer details | BR7.1 to BR7.4 | Stored answer, 410, 404, 503 |
| 8 Operation | BR8.1, BR8.2 | Memory limit, README with the owner tasks |

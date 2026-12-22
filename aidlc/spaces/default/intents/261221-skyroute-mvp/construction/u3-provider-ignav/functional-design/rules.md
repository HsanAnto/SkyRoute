# Business Rules - u3-provider-ignav

Inputs: `inception/user-stories/stories.md` (US2.4, US2.6), `inception/requirements-analysis/requirements.md` (FR4, FR7.1, NFR17), `inception/contract-design/contract-summary.md` (C1, C2, C8), `inception/domain-design/components.md`, `functional-design-questions.md` Q1 to Q3, and Ignav's public specification.

Rules named "U2 BRx.y" are the rules of the search service already built; this Unit uses them unchanged unless it says otherwise. Groups 1 to 4 belong to the adapter and group 5 to `search-service`.

```yaml
rules:
  # Group 1 - real calls and their safety
  - id: BR1.1
    statement: Real calls are off unless the owner turns them on
    category: policy
    applies_to: CallMode
    trigger: service start
    logic: IF realCalls is not set to true THEN every call goes to the stand-in; in the test profile it is always off, and turning it on there stops the start
    violation: the test profile does not start with real calls on
    source: FR4.1
  - id: BR1.2
    statement: One switch decides the address and the realCall flag together
    category: constraint
    applies_to: CallMode, BookingLinkResult.realCall
    trigger: every call
    logic: IF realCalls is true THEN use the fixed real address and answer realCall true; ELSE use the stand-in address and answer realCall false; no other setting changes either one
    violation: not possible by configuration
    source: FR4.1, FR4.5, ADR-002
  - id: BR1.3
    statement: The adapter does not start with an unsafe or incomplete configuration
    category: constraint
    applies_to: CallMode
    trigger: service start
    logic: IF realCalls is true AND the key is missing or blank, OR realCalls is false AND the stand-in address is missing, OR the stand-in address is Ignav's domain or a subdomain of it (compared without case or a trailing dot) THEN stop
    violation: start-up fails naming the setting, never its value when it is the key
    source: FR4.1, NFR17, C-F2
  - id: BR1.4
    statement: One contract request makes at most one request to Ignav
    category: constraint
    applies_to: search, link lookup
    trigger: every call
    logic: No retry, no following of redirects, and no call at start-up, on a timer or from a health check; a redirect is a failure (BR3.6)
    violation: not applicable
    source: FR4.2, NFR17, project correction on phase 2 resilience
  - id: BR1.5
    statement: The key is sent only to the real address and shown nowhere
    category: policy
    applies_to: CallMode.apiKey
    trigger: every call, every log line
    logic: Send it only when realCalls is true; never write it, or an Ignav token, to a log, a trace, an answer or an error message; IF a key is set while realCalls is false THEN ignore it
    violation: not applicable
    source: project rule on secrets, F1-3
  - id: BR1.6
    statement: Every real call, search or link, is covered by a reservation made first in search-service
    category: constraint
    applies_to: search, link lookup
    trigger: before search-service calls the adapter
    logic: search-service calls the adapter only with a reservation (U2 BR5.1); it is the only caller of the adapter, which is reachable only on the internal network
    violation: no call is made
    source: FR4.2, FR4.4, ADR 0007

  # Group 2 - asking Ignav
  - id: BR2.1
    statement: A request that breaks the contract is refused before calling Ignav
    category: validation
    applies_to: ProviderSearchRequest
    trigger: C2 search
    logic: IF any constraint of ProviderSearchRequest fails THEN answer 400 naming the fields; Ignav is not called
    violation: 400 /problems/validation
    source: C2
  - id: BR2.2
    statement: A return date makes it a round trip, priced as a whole
    category: policy
    applies_to: ProviderSearchRequest
    trigger: C2 search
    logic: IF returnDate is present THEN use Ignav's round-trip search ELSE its one-way search
    violation: not applicable
    source: FR3.1, docs/03
  - id: BR2.3
    statement: Prices are asked for the country of the traveler's currency
    category: policy
    applies_to: ProviderSearchRequest.preferredCurrency
    trigger: C2 search
    logic: USD asks for the US, EUR for Spain, COP for Colombia; absent or any other currency asks for the US; the answer keeps the currency Ignav states, whatever was asked
    violation: not applicable
    source: FR3.6, Q2
  - id: BR2.4
    statement: Passengers and cabin keep their meaning
    category: policy
    applies_to: ProviderSearchRequest
    trigger: C2 search
    logic: Adults and children go as they are; every infant travels on an adult's lap; each cabin maps to Ignav's cabin of the same name
    violation: not applicable
    source: FR3.7
  - id: BR2.5
    statement: Fares sold only by agencies are left out unless the setting includes them
    category: policy
    applies_to: CallMode.includeAgencies
    trigger: C2 search, link lookup
    logic: Send the setting with every search and every link lookup
    violation: not applicable
    source: Q3

  # Group 3 - reading Ignav's search answer
  - id: BR3.1
    statement: Each direction becomes one slice, with the marketing carrier's flights
    category: policy
    applies_to: Slice, Segment
    trigger: search answer
    logic: The outbound leg is the first slice and the inbound leg the second; carrier, name and number are the marketing carrier's; the flight number is the carrier code followed by the number, and the code is not repeated when Ignav already includes it; times are the airport's local times; carrier and aircraft names are cut at 60 characters; the operating carrier is not shown
    violation: see BR3.3
    source: C1 Segment, C2
  - id: BR3.2
    statement: The price is Ignav's amount, read exactly
    category: calculation
    applies_to: ProviderOffer.price
    trigger: search answer
    logic: Read the number as a decimal with its exact digits and write it as a decimal string with 2 decimals, rounding half-even if there are more; take it as the total for all passengers; keep an amount Ignav marks unverified when it is above 0
    violation: see BR3.3
    source: FR3.6, C2, project rule on money
  - id: BR3.3
    statement: One unusable itinerary does not discard the others
    category: policy
    applies_to: ProviderOffer
    trigger: search answer
    logic: IF an itinerary has no token or one over 2048 characters, no amount above 0, no currency, no segment or more than four segments in a direction, a round trip without an inbound leg, OR a segment without marketing carrier code (at most 3 characters), flight number (at most 8 with the code), airport or readable local time THEN leave it out, log the reason and count it; a missing duration is worked out from the UTC times of the first departure and last arrival, and the itinerary is left out when either UTC time is absent
    violation: the itinerary is left out
    source: C2, U2 BR3.3
  - id: BR3.4
    statement: An offer has a stable ID made from its flights, and keeps Ignav's token beside it
    category: policy
    applies_to: ProviderOffer.providerOfferId, ProviderOffer.bookingToken
    trigger: search answer
    logic: The ID is a fingerprint of the cabin and, for every segment in order, the carrier, flight number, airports and local departure; IF two itineraries of one answer have the same ID THEN keep the cheaper, or the first at equal price; prices in different currencies are not compared and the first is kept
    violation: not applicable
    source: C2, U2 OfferId
  - id: BR3.5
    statement: Nothing to sell is an empty answer, not a failure
    category: policy
    applies_to: search answer
    trigger: search answer
    logic: IF Ignav answers with no itineraries, OR says the route is not found, OR says it cannot serve that search (for example a date not on sale yet) THEN answer 200 with no offers and the realCall flag of BR1.2
    violation: not applicable
    source: FR3.3, AC2.3.4
  - id: BR3.6
    statement: Every other result is a provider error, with its cause only in the log
    category: policy
    applies_to: search answer, link answer
    trigger: any call to Ignav
    logic: IF the call cannot connect, takes longer than its time limit, is redirected, answers with an error not named in BR3.5, BR4.3 or BR4.4, or cannot be read THEN answer 502; log Ignav's error code and status, not its message; a refused key, a billing stop, an unverified account or a spending limit is logged as needing the owner
    violation: 502 /problems/provider-error
    source: C2, FR3.3
  - id: BR3.7
    statement: A successful answer that cannot be used still counts as a real call
    category: constraint
    applies_to: search answer, link answer
    trigger: Ignav answered with success
    logic: IF realCalls is true AND Ignav answered with success AND the body cannot be read whole (malformed, cut off, too large or not finished in time), or has itineraries and none is usable THEN the 502 carries realCall true; search-service then keeps the reservation and does not count a failed call; in every other case the 502 carries no realCall
    violation: not applicable
    source: FR4.5, NFR17

  - id: BR3.8
    statement: An answer has at most 200 offers
    category: constraint
    applies_to: search answer
    trigger: more than 200 usable itineraries
    logic: Keep the 200 with the lowest price, then in Ignav's order; IF prices are in more than one currency THEN keep the first 200 in Ignav's order; log how many were left out
    violation: the rest are left out
    source: U2 BR4.3 and the 1 MB limit of a stored result

  # Group 4 - choosing the booking link
  - id: BR4.1
    statement: The link is one purchase for the whole trip, the most precise first
    category: policy
    applies_to: LinkCandidate
    trigger: link lookup
    logic: Keep candidates that cover every direction asked for in BookingLinkRequest.slices in one purchase and, unless includeAgencies is true, whose seller is stated to be the airline; order by exact flight before the rest, then lowest price in the currency Ignav states for the itinerary, with unpriced or other-currency links last, then Ignav's own order; take the first that passes BR4.2
    violation: see BR4.3
    source: FR7.1, Q1, Q3
  - id: BR4.2
    statement: Only a secure web address is given to the traveler
    category: validation
    applies_to: BookingLinkResult.bookingLink
    trigger: link lookup
    logic: IF the address has no scheme THEN read it as a secure one; it is usable only when it is then a secure web address with a public host name, no user name or password and at most 2048 characters; otherwise skip the candidate and log its reason, not the address
    violation: the candidate is skipped
    source: FR7.1, C1
  - id: BR4.3
    statement: No suitable link is an answer, not a failure
    category: policy
    applies_to: BookingLinkResult
    trigger: link lookup
    logic: IF Ignav says it has no link for the itinerary, OR no candidate passes BR4.1 and BR4.2 THEN answer 200 with available false and the realCall flag of BR1.2
    violation: not applicable
    source: AC2.4.3
  - id: BR4.4
    statement: A token Ignav no longer knows means the offer is gone
    category: policy
    applies_to: ProviderOffer.bookingToken
    trigger: link lookup
    logic: IF Ignav says the token is not found THEN answer that the offer is no longer available
    violation: 410 /problems/offer-unavailable
    source: C2, Q1
  - id: BR4.5
    statement: A lookup request that breaks the contract is refused before calling Ignav
    category: validation
    applies_to: BookingLinkRequest
    trigger: C2 link lookup
    logic: IF the token or slices breaks its constraint THEN answer 400 naming the field; Ignav is not called; search-service treats a 400 as a failed lookup (BR5.5, BR5.7)
    violation: 400 /problems/validation
    source: C2

  # Group 5 - the press, in search-service
  - id: BR5.1
    statement: An offer says when its link can be asked for
    category: policy
    applies_to: Offer
    trigger: search answer, offer details
    logic: IF the offer has no bookingLink AND has a bookingToken AND its search is stored THEN bookingLinkOnRequest is true ELSE it is absent, so a search that could not be stored shows no link instead of one that answers 410; the token itself is never sent to the browser
    violation: not applicable
    source: FR7.1, AC2.4.3, Q1
  - id: BR5.2
    statement: A link already looked up is answered again with no call
    category: policy
    applies_to: StoredLink
    trigger: link request
    logic: IF the offer already has a bookingLink, OR an unexpired StoredLink of the same storing exists for it, with or without a link THEN answer from it; checked before the quota, so it also answers when the quota is used up
    violation: not applicable
    source: FR4.5, AC2.4.2, Q1
  - id: BR5.3
    statement: Presses for the same offer at the same time make one call and get the same answer
    category: constraint
    applies_to: LookupClaim
    trigger: link request with no stored link
    logic: In one step that only one press can win, IF a stored link exists THEN answer it, ELSE IF no claim exists THEN take it as RUNNING and look the link up, ELSE follow the claim; the holder stores the link and removes the claim together, or sets the claim to PAUSED, GONE, FAILED or NOT_STARTED for 5 s; a press that follows a claim makes no call and gives the holder's answer, waiting while it is RUNNING; NOT_STARTED also keeps which 503 of BR5.7 the holder answered; IF the claim disappears without a stored link, or the time limit passes first THEN it answers as a failed lookup; IF the store stops answering while it waits THEN it answers 503 service-unavailable
    violation: the answer of BR5.4 or BR5.7 that matches the state
    source: FR4.2, NFR17, Q1
  - id: BR5.4
    statement: A lookup reserves one call against the same limits as a search
    category: constraint
    applies_to: Reservation, UsageCounter
    trigger: claim taken
    logic: Reserve by U2 BR5.1 to BR5.3 and U2 BR5.7, on the same lifetime, daily and failed-call counters; at a limit the adapter is not called
    violation: 503 /problems/provider-paused
    source: FR4.2, FR4.4, AC2.6.2, AC2.6.4
  - id: BR5.5
    statement: The reservation is settled by what the call was, exactly as for a search
    category: policy
    applies_to: Reservation
    trigger: lookup finished
    logic: IF the adapter answered with success and realCall true, with or without a link, OR failed with realCall true (BR3.7), OR answered with success without a readable realCall THEN keep it; IF it was simulated or never sent THEN give it back; IF it failed in any other way, timed out or was answered 400 or 410 THEN give it back and count a failed call
    violation: not applicable
    source: FR4.5, U2 BR5.4, U2 BR5.5, U2 BR5.7
  - id: BR5.6
    statement: The answer is stored for as long as its search
    category: policy
    applies_to: StoredLink
    trigger: adapter answered 200
    logic: Store the result, also when there is no link, until the StoredResult expires; a failed, paused or gone answer is not stored; IF storing fails THEN still answer the link and log it; a press following that claim answers as a failed lookup
    violation: not applicable
    source: Q1
  - id: BR5.7
    statement: Every other end of a press has its own answer, and no link is ever guessed
    category: policy
    applies_to: link request
    trigger: link request
    logic: IF the ID is not an offer ID THEN 404; IF the stored search is gone or does not hold the offer, or the adapter answered 410 THEN 410; IF the store cannot be read, claimed or reserved in THEN 503 service-unavailable, with no call; IF the adapter failed or timed out, its answer cannot be read or its link is not a secure address, or too many calls to it are already running THEN 503 no-provider-available; IF the offer has neither a link nor a token THEN 200 with available false
    violation: 404 /problems/not-found, 410 /problems/offer-unavailable, 503 /problems/service-unavailable, 503 /problems/no-provider-available
    source: Q1, U2 BR5.6, and the U2 rules for offer details that are gone or unknown
  - id: BR5.8
    statement: A press is answered within the gateway's time limit
    category: constraint
    applies_to: link request
    trigger: link request
    logic: The lookup has its own time budget, shorter than a search's because the press uses the store more often; the whole press, waiting included, ends inside the gateway's 5 s; the limits are NFR1.4 to NFR1.6
    violation: 503 /problems/no-provider-available
    source: C8, U2 WF2
  - id: BR5.9
    statement: Lookups are measured and traced like searches, apart from them
    category: policy
    applies_to: link request
    trigger: every press that ends
    logic: Count per provider the outcome (stored, found, none, paused, gone, failed, not started; a press that waited counts with the result it gave) and the latency, under names separate from searches; send the correlation ID to the adapter; log neither the link's path or query nor the token
    violation: not applicable
    source: FR16.1, FR16.3, C8
  - id: BR5.10
    statement: When Ignav no longer knows an offer, its stored search is discarded
    category: policy
    applies_to: StoredResult
    trigger: the adapter answered 410
    logic: Remove the StoredResult only if it still has the same storingId; the next equal search then calls Ignav and gets new tokens, and later presses on the old offers answer 410 with no call
    violation: IF removing fails THEN it is logged and the entry ends at its expiresAt
    source: FR4.2, NFR17, Q1

  # Group 6 - operation
  - id: BR6.1
    statement: Both services stay within the memory limit agreed for every service
    category: constraint
    applies_to: IgnavAdapter, SearchService
    trigger: service start
    logic: IF the services start THEN each heap is capped at 384 MB and the phase 1 demo passes on the stand-in
    violation: the stack check fails and names the service
    source: NFR16
  - id: BR6.2
    statement: The READMEs say how to start, configure, test and switch to real calls
    category: policy
    applies_to: IgnavAdapter, SearchService
    trigger: pull request
    logic: IF the adapter README lacks the switch, the key's variable name and where it goes, the steps of WF4, or what each link press costs THEN the definition of done is not met
    violation: the pull request checklist is not complete
    source: NFR13
```

## Summary

| Group | Rules | What they settle |
| --- | --- | --- |
| 1 Real calls | BR1.1 to BR1.6 | Off by default, one switch, safe start, one call per request, key secrecy, reservation first |
| 2 Asking | BR2.1 to BR2.5 | Validation, one way or round trip, country, passengers, agencies |
| 3 Reading | BR3.1 to BR3.8 | Slices, price, unusable itineraries, IDs, empty answers, failures, charged failures, size |
| 4 Link choice | BR4.1 to BR4.5 | Which link, secure addresses, no link, unknown token, request check |
| 5 The press | BR5.1 to BR5.10 | On request, stored answer, one call for two presses, quota, answers, time, measurements, forgotten offers |
| 6 Operation | BR6.1, BR6.2 | Memory limit, READMEs |

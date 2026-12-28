# Entities - u7-multi-provider-search

Inputs: `inception/units-generation/unit-of-work.md` (U7), `inception/units-generation/unit-of-work-story-map.md`, `inception/user-stories/stories.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (SearchService, ApiGateway), `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q8.

This Unit extends the `search-service` of U2 and U3. The block lists only what is new and what changes; `change: extended` means that every attribute not listed stays as U2 and U3 define it. Nothing new is stored: the state of the circuit breakers lives in the memory of the service, and the measurements of the gateway are metrics.

```yaml
entities:
  # Configuration
  - name: ProviderProfile
    kind: configuration entity
    change: extended
    description: How the service treats one provider; now one profile for each of the three providers
    attributes:
      - { name: provider, type: string, required: true, unique: true, allowed_values: [IGNAV, SERPAPI, SKYROUTE_AIR] }
      - { name: active, type: boolean, required: true, default: "true for IGNAV; SERPAPI and SKYROUTE_AIR are switched on by the local stack", constraints: an inactive provider is neither asked nor listed }
      - { name: timeBudget, type: duration, required: true, default: "12.3 s for IGNAV, 4 s for SERPAPI and SKYROUTE_AIR", constraints: covers everything done for one search with that provider after its store read and first reservation, the retry included }
      - { name: retryWindow, type: duration, required: true, default: 2 s, constraints: "a failure that comes later than this after the first call started is not retried; shorter than timeBudget" }
      - { name: retryWait, type: duration, required: true, default: 200 ms, constraints: wait before the retry; part of timeBudget }
      - { name: cacheDuration, type: duration, required: false, default: "30 min for IGNAV and SERPAPI; none for SKYROUTE_AIR" }
      - { name: lifetimeTotal, type: integer, required: false, min: 1, default: "1000 for IGNAV" }
      - { name: callsAlreadyUsed, type: integer, required: false, min: 0, default: 0, constraints: "real calls the provider has received that the lifetime counter does not hold (F2-10); only for a provider with a lifetimeTotal" }
      - { name: monthlyLimit, type: integer, required: false, min: 1, default: "250 for SERPAPI" }
      - { name: dailyCap, type: integer, required: false, min: 1, default: "30 for IGNAV and SERPAPI" }
      - { name: failedCallCap, type: integer, required: false, min: 1, default: "30 for IGNAV and SERPAPI" }
    constraints:
      - At least one provider is active
      - SKYROUTE_AIR has no limit, so its calls need no reservation

  - name: BreakerSettings
    kind: configuration entity
    description: When a provider is left alone after repeated failures; the same values for every provider
    attributes:
      - { name: callsObserved, type: integer, required: true, min: 1, default: 10 }
      - { name: failurePercent, type: integer, required: true, min: 1, max: 100, default: 50 }
      - { name: openDuration, type: duration, required: true, default: 30 s }

  - name: BestWeights
    kind: configuration entity
    description: What "Best" values (FR5.3)
    attributes:
      - { name: price, type: integer, required: true, min: 0, max: 100, default: 60 }
      - { name: duration, type: integer, required: true, min: 0, max: 100, default: 30 }
      - { name: stops, type: integer, required: true, min: 0, max: 100, default: 10 }
    constraints:
      - The three add up to 100

  # Asking the providers
  - name: ProviderCircuit
    kind: entity
    description: Whether searches may call one provider now
    attributes:
      - { name: provider, type: string, required: true, unique: true, references: ProviderProfile.provider }
      - { name: state, type: string, required: true, allowed_values: [CLOSED, OPEN, TRIAL], default: CLOSED }
      - { name: recentCalls, type: list of boolean, required: true, constraints: "whether each of the last callsObserved counted calls failed; empty at start-up and after closing" }
      - { name: openedAt, type: instant, required: false, constraints: "present in OPEN; measured with a clock that never goes back" }
      - { name: trialRunning, type: boolean, required: true, default: false, constraints: "true only in TRIAL, while one search makes the trial; taken by one search only" }
    constraints:
      - One for each active provider, in the memory of the service; a restart closes all of them
    relationships:
      - { to: ProviderProfile, cardinality: one to one, direction: ProviderCircuit guards ProviderProfile }

  - name: ProviderCall
    kind: value object
    description: One request to an adapter for a search; a search makes one or two for each provider
    attributes:
      - { name: attempt, type: integer, required: true, min: 1, max: 2 }
      - { name: reservation, type: Reservation, required: false, constraints: present for a provider with a limit; each attempt has its own }
      - { name: result, type: string, required: true, allowed_values: [REAL, SIMULATED, NEVER_SENT, FAILED, UNCERTAIN], constraints: decides how the reservation is settled (BR1.5) }
    relationships:
      - { to: Reservation, cardinality: one to zero or one, direction: ProviderCall is covered by Reservation }

  # The answer
  - name: SearchResult
    kind: value object
    change: extended
    description: The answer to one search (C1), now from several providers
    attributes:
      - { name: status, type: string, required: true, allowed_values: [COMPLETE, PARTIAL] }
      - { name: providers, type: list of ProviderOutcome, required: true, min: 1, constraints: "one for each active provider, always in the order IGNAV, SERPAPI, SKYROUTE_AIR" }
      - { name: offers, type: list of Offer, required: true, constraints: "one for each itineraryKey, and one for each offer that cannot be grouped (BR4.1); in the default order; may be empty" }
      - { name: tags, type: SearchTags, required: false, constraints: absent when there are no offers }
    relationships:
      - { to: ProviderOutcome, cardinality: one to many, direction: SearchResult contains ProviderOutcome }
      - { to: Offer, cardinality: one to many, direction: SearchResult contains Offer }
      - { to: SearchTags, cardinality: one to zero or one, direction: SearchResult contains SearchTags }

  - name: ProviderOutcome
    kind: value object
    change: extended
    description: What happened with one provider in one search
    attributes:
      - { name: status, type: string, required: true, allowed_values: [OK, TIMEOUT, ERROR, CIRCUIT_OPEN, SKIPPED_QUOTA] }
      - { name: offers, type: integer, required: true, min: 0, constraints: "offers of this provider shown in the answer, on a card or as another site of a card" }
      - { name: latencyMs, type: integer, required: true, min: 0, constraints: "from the start of the search to the end of this provider's part, the retry included" }

  - name: Offer
    kind: value object
    change: extended
    description: One flight at its cheapest site
    attributes:
      - { name: alsoAvailableAt, type: list of OtherSite, required: false, constraints: "absent when no other provider sells the same flight; at most one entry for each other provider" }
    relationships:
      - { to: OtherSite, cardinality: one to many, direction: Offer lists OtherSite }

  - name: OtherSite
    kind: value object
    description: The same flight at another provider
    attributes:
      - { name: provider, type: string, required: true, constraints: never the provider of the card }
      - { name: offerId, type: OfferId, required: true, constraints: new in C1; opens the details and the booking link of this site's own offer }
      - { name: price, type: Money, required: true, constraints: in the requested currency; not lower than the price of the card }
      - { name: approximatePrice, type: boolean, required: true }
      - { name: bookingLink, type: absolute web address, required: false }
      - { name: bookingLinkOnRequest, type: boolean, required: false, constraints: "new in C1; true or absent, as on Offer" }

  - name: SearchTags
    kind: value object
    description: The offers that stand out (C1 tags)
    attributes:
      - { name: cheapest, type: OfferId, required: true }
      - { name: fastest, type: OfferId, required: true }
      - { name: best, type: OfferId, required: true, constraints: the first offer of the list }
    constraints:
      - Each names an offer of the same answer; one offer may have several tags

  # Measured at the gateway (F2-11)
  - name: SearchSummary
    kind: value object
    description: What search-service tells the gateway about a search, in the response header X-Search-Summary, which never reaches the browser
    attributes:
      - { name: tripType, type: string, required: true, allowed_values: [ONE_WAY, ROUND_TRIP] }
      - { name: source, type: string, required: true, allowed_values: [LIVE, STORED], constraints: "STORED only when at least one active provider can be stored and every such provider answered from a stored result" }
    constraints:
      - Written as tripType, a semicolon and source, with no spaces, for example ROUND_TRIP;LIVE

  - name: SearchTime
    kind: measurement
    description: The time of one search, from its arrival at the gateway to the end of its answer
    attributes:
      - { name: tripType, type: string, required: true, allowed_values: [ONE_WAY, ROUND_TRIP, UNKNOWN] }
      - { name: source, type: string, required: true, allowed_values: [LIVE, STORED, UNKNOWN] }
      - { name: answered, type: boolean, required: true, constraints: true for a 200 }
      - { name: duration, type: duration, required: true }
    constraints:
      - Carries no airport, date, offer or correlation ID
```

## Summary

- **Configuration**: three provider profiles instead of one, with the time in which a failure may be retried and the calls already used; the settings of the circuit breaker; the weights of "Best".
- **One search**: each provider gets one or two `ProviderCall`s, guarded by its `ProviderCircuit`. The `SearchResult` has one `Offer` for each flight, the other sites of that flight in `OtherSite`, and `SearchTags`.
- **Measurements**: `SearchSummary` travels from `search-service` to the gateway, which records a `SearchTime` for every search.
- `StoredResult`, `UsageCounter`, `Reservation`, `StoredLink` and the reference data stay as they are, now for each provider that needs them.

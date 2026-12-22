# Entities - u2-search-service

Inputs: `inception/units-generation/unit-of-work.md` (U2), `inception/units-generation/unit-of-work-story-map.md`, `inception/user-stories/stories.md`, `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (SearchService), `inception/contract-design/contract-summary.md` (C1, C2, C7), `functional-design-questions.md` Q1 to Q4.

The service owns no permanent business records. It keeps two kinds of data in its fast store: provider results that expire after 30 minutes, and usage counters that must survive a restart. Airports and exchange rates are read-only reference data loaded at start-up. Everything else lives for one request.

```yaml
entities:
  # Reference data, read-only
  - name: Airport
    kind: reference entity
    description: A commercial airport the traveler can choose (FR2.1, FR2.2)
    attributes:
      - { name: iataCode, type: string, required: true, unique: true, constraints: three uppercase letters }
      - { name: name, type: string, required: true, constraints: not blank }
      - { name: city, type: string, required: true, constraints: "the airport name when the dataset has no city" }
      - { name: country, type: string, required: true, constraints: country name in English }
      - { name: size, type: string, required: true, allowed_values: [LARGE, MEDIUM, SMALL], constraints: used only for ordering; not in the C1 answer }
    constraints:
      - Loaded from a dated snapshot of the OurAirports open dataset bundled with the service
      - Only rows of type large, medium or small airport, with an IATA code and scheduled service, are kept; heliports, seaplane bases, balloonports and closed airports are left out
      - When two dataset rows share an IATA code, the larger airport is kept; at equal size, the first row

  - name: ExchangeRates
    kind: reference entity
    description: Fixed rates from the shared configuration file (C7, FR3.6)
    attributes:
      - { name: version, type: string, required: true, constraints: date the rates were set }
      - { name: base, type: string, required: true, allowed_values: [USD] }
      - { name: rates, type: map of currency to decimal, required: true, constraints: "units per 1 USD for USD, EUR and COP; each greater than 0; USD is 1" }
    constraints:
      - Read once at start-up; never floating point

  - name: ProviderProfile
    kind: configuration entity
    description: How the service treats one provider; limits are configuration, not code
    attributes:
      - { name: provider, type: string, required: true, unique: true, allowed_values: [IGNAV, SERPAPI, SKYROUTE_AIR] }
      - { name: active, type: boolean, required: true, default: "true for IGNAV, false for the others in this Unit" }
      - { name: timeBudget, type: duration, required: true, default: 3 s }
      - { name: cacheDuration, type: duration, required: false, default: "30 min for IGNAV and SERPAPI; none for SKYROUTE_AIR", constraints: "none means never cached; the default is per provider" }
      - { name: lifetimeTotal, type: integer, required: false, min: 1, default: "1000 for IGNAV" }
      - { name: monthlyLimit, type: integer, required: false, min: 1, default: "250 for SERPAPI" }
      - { name: dailyCap, type: integer, required: false, min: 1, default: "30 for IGNAV and SERPAPI" }
      - { name: failedCallCap, type: integer, required: false, min: 1, default: "30 for IGNAV and SERPAPI", constraints: failed calls allowed in one UTC day }
      - { name: cutOffPercent, type: integer, required: true, min: 1, max: 100, default: 90, constraints: applies to lifetimeTotal and monthlyLimit only }
    constraints:
      - A provider with at least one limit is metered; a provider with none is not
      - In this Unit exactly one provider, IGNAV, is active

  # Search request and result
  - name: SearchRequest
    kind: value object
    description: What the traveler asks for (C1)
    attributes:
      - { name: origin, type: string, required: true, references: Airport.iataCode }
      - { name: destination, type: string, required: true, references: Airport.iataCode }
      - { name: departureDate, type: date, required: true }
      - { name: returnDate, type: date, required: false, constraints: absent means one way }
      - { name: passengers, type: Passengers, required: true }
      - { name: cabin, type: string, required: true, allowed_values: [ECONOMY, PREMIUM_ECONOMY, BUSINESS, FIRST] }
      - { name: currency, type: string, required: true, allowed_values: [USD, EUR, COP] }
    constraints:
      - Exists only when every rule of group 2 in rules.md holds

  - name: Passengers
    kind: value object
    description: Passenger counts (FR3.7)
    attributes:
      - { name: adults, type: integer, required: true, min: 1, max: 9 }
      - { name: children, type: integer, required: false, default: 0, min: 0, max: 8 }
      - { name: infants, type: integer, required: false, default: 0, min: 0, max: 4 }
    constraints:
      - adults + children + infants is between 1 and 9
      - infants is not greater than adults

  - name: SearchResult
    kind: value object
    description: The answer to one search (C1)
    attributes:
      - { name: searchId, type: string, required: true, unique: true, constraints: new for every search }
      - { name: status, type: string, required: true, allowed_values: [COMPLETE, PARTIAL] }
      - { name: providers, type: list of ProviderOutcome, required: true, min: 1 }
      - { name: offers, type: list of Offer, required: true, constraints: may be empty; ordered }
    relationships:
      - { to: ProviderOutcome, cardinality: one to many, direction: SearchResult contains ProviderOutcome }
      - { to: Offer, cardinality: one to many, direction: SearchResult contains Offer }

  - name: ProviderOutcome
    kind: value object
    description: What happened with one provider in one search (C1 ProviderStatus)
    attributes:
      - { name: provider, type: string, required: true }
      - { name: status, type: string, required: true, allowed_values: [OK, TIMEOUT, ERROR, SKIPPED_QUOTA], constraints: CIRCUIT_OPEN exists in C1 and is first used in phase 2 }
      - { name: offers, type: integer, required: true, min: 0, constraints: 0 unless status is OK }
      - { name: fromCache, type: boolean, required: true, constraints: true only when the offers came from a StoredResult }
      - { name: latencyMs, type: integer, required: true, min: 0, constraints: measured with a clock that never goes back }

  - name: Offer
    kind: value object
    description: One bookable itinerary priced for the traveler (C1)
    attributes:
      - { name: offerId, type: OfferId, required: true, unique: true }
      - { name: provider, type: string, required: true }
      - { name: itineraryKey, type: string, required: true, constraints: "fingerprint of carrier, flight number and departure of every segment, in order" }
      - { name: price, type: Money, required: true, constraints: "in the requested currency; the total for all passengers and all slices" }
      - { name: approximatePrice, type: boolean, required: true, constraints: true only when the price was converted }
      - { name: bookingType, type: string, required: true, allowed_values: [REDIRECT, DIRECT] }
      - { name: bookingLink, type: absolute web address, required: false, constraints: secure web address only; absent when the provider sent none }
      - { name: slices, type: list of Slice, required: true, min: 1, max: 2 }

  - name: OfferId
    kind: value object
    description: Opaque public identifier of an offer
    attributes:
      - { name: provider, type: string, required: true }
      - { name: providerOfferId, type: string, required: true, constraints: not blank; kept exactly as received }
      - { name: searchFingerprint, type: string, required: false, constraints: fingerprint of the SearchKey; present for every provider whose results are stored }
    constraints:
      - Written as one text value safe in a web address, at most 512 characters; clients never interpret it
      - The same search gives the same offer the same ID, whether it came from the provider or from the store
      - It carries no secret and grants no access; the offers it names are public

  - name: Slice
    kind: value object
    description: One direction of the trip
    attributes:
      - { name: origin, type: string, required: true }
      - { name: destination, type: string, required: true }
      - { name: durationMinutes, type: integer, required: true, min: 1 }
      - { name: stops, type: integer, required: true, constraints: number of segments minus 1 }
      - { name: segments, type: list of Segment, required: true, min: 1 }

  - name: Segment
    kind: value object
    description: One flight
    attributes:
      - { name: carrier, type: string, required: true }
      - { name: carrierName, type: string, required: false }
      - { name: flightNumber, type: string, required: true }
      - { name: origin, type: string, required: true }
      - { name: destination, type: string, required: true }
      - { name: departure, type: local date and time, required: true, constraints: local time of the departure airport }
      - { name: arrival, type: local date and time, required: true, constraints: local time of the arrival airport; may read earlier than departure across time zones }
      - { name: aircraft, type: string, required: false }

  - name: Money
    kind: value object
    description: Amount and currency
    attributes:
      - { name: amount, type: decimal, required: true, constraints: never floating point; written as a decimal string }
      - { name: currency, type: string, required: true, constraints: ISO 4217 code }

  # Kept in the service's fast store
  - name: SearchKey
    kind: value object
    description: Identifies equal searches for one provider (D7)
    attributes:
      - { name: provider, type: string, required: true }
      - { name: request, type: SearchRequest, required: true, constraints: "every field takes part, currency included; a missing return date and default passenger counts have one fixed form" }

  - name: StoredResult
    kind: entity
    description: The usable offers one provider returned for one SearchKey
    attributes:
      - { name: key, type: SearchKey, required: true, unique: true }
      - { name: formatVersion, type: integer, required: true, constraints: an entry with another version is treated as absent }
      - { name: passengers, type: Passengers, required: true }
      - { name: offers, type: list of ProviderOffer, required: true, constraints: may be empty; prices in the provider's own currency }
      - { name: expiresAt, type: instant, required: true, constraints: time stored plus cacheDuration }
    relationships:
      - { to: ProviderOffer, cardinality: one to many, direction: StoredResult contains ProviderOffer }

  - name: ProviderOffer
    kind: value object
    description: An offer as the provider returned it (C2), before pricing for the traveler
    attributes:
      - { name: providerOfferId, type: string, required: true, constraints: "1 to 256 printable ASCII characters; unique within one provider answer" }
      - { name: price, type: Money, required: true, constraints: "in the provider's own currency; greater than 0; the total for all passengers of the request, infants included, and all slices; an adapter whose provider quotes per person adds them up" }
      - { name: bookingType, type: string, required: true, allowed_values: [REDIRECT, DIRECT] }
      - { name: bookingLink, type: absolute web address, required: false }
      - { name: slices, type: list of Slice, required: true, min: 1, max: 2 }

  - name: UsageCounter
    kind: entity
    description: Calls counted for one provider in one period (FR4.2 to FR4.5)
    attributes:
      - { name: provider, type: string, required: true }
      - { name: kind, type: string, required: true, allowed_values: [SUCCESSFUL_REAL, FAILED], constraints: FAILED exists only for days and is never given back }
      - { name: period, type: string, required: true, allowed_values: "LIFETIME, one UTC month, or one UTC day" }
      - { name: used, type: integer, required: true, default: 0, min: 0 }
    constraints:
      - provider, kind and period together are unique
      - LIFETIME counters never expire, are never evicted and survive a restart of the store
      - Month and day counters may be removed only after their period has ended

  - name: Reservation
    kind: value object
    description: One call taken from every limit of a provider before calling it (Q3)
    attributes:
      - { name: provider, type: string, required: true }
      - { name: periods, type: list of string, required: true, min: 1, constraints: the exact periods that were increased }
    constraints:
      - Ends exactly once, kept or given back
    relationships:
      - { to: UsageCounter, cardinality: one to many, direction: Reservation increases UsageCounter }
```

## Summary

- **Reference data**: `Airport`, `ExchangeRates` and `ProviderProfile` are loaded at start-up and never change while the service runs.
- **One request**: `SearchRequest` and `Passengers` come in; `SearchResult`, `ProviderOutcome`, `Offer`, `Slice`, `Segment` and `Money` go out.
- **Stored**: `StoredResult` lasts 30 minutes and serves both repeated searches and offer details. `UsageCounter` protects the free allowances.
- `StoredResult` keeps the provider's own price, so offer details can be shown in any of the three currencies and a change of rates applies after a restart without clearing anything.
- `OfferId` carries the fingerprint of the search it came from. This is how offer details find the stored result with no second index to keep in step.

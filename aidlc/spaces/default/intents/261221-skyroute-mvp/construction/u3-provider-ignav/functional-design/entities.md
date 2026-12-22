# Entities - u3-provider-ignav

Inputs: `inception/units-generation/unit-of-work.md` (U3), `inception/units-generation/unit-of-work-story-map.md`, `inception/user-stories/stories.md` (US2.4, US2.6), `inception/requirements-analysis/requirements.md`, `inception/domain-design/components.md` (IgnavAdapter, SearchService), `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q3, and Ignav's public specification (version 1.0.0, read 2026-12-22).

The adapter keeps no data. It translates one request at a time between the internal provider contract (C2) and Ignav. The only new stored data is the booking link, kept by `search-service` beside the search it belongs to.

"Stand-in" is the simulated Ignav used by default. "Token" is Ignav's own identifier of an itinerary (`ignav_id`), needed to ask for its booking link.

```yaml
entities:
  # Adapter configuration
  - name: CallMode
    kind: configuration entity
    description: Whether the adapter talks to the stand-in or to the real Ignav (FR4.1, ADR-002)
    attributes:
      - { name: realCalls, type: boolean, required: true, default: false }
      - { name: standInAddress, type: absolute web address, required: false, constraints: "required when realCalls is false; must not be Ignav's domain or a subdomain of it" }
      - { name: realAddress, type: absolute web address, required: true, default: "https://ignav.com", constraints: "fixed; secure address only; not a deployment setting" }
      - { name: apiKey, type: secret text, required: false, constraints: "required when realCalls is true; read from the environment only; never logged, returned or sent to the stand-in" }
      - { name: includeAgencies, type: boolean, required: true, default: false, constraints: Q3 }
    constraints:
      - Read once at start-up; changing it needs a restart
      - realCalls alone decides the address used and the realCall flag of every answer

  # Search, C2 side
  - name: ProviderSearchRequest
    kind: value object
    description: The search as search-service sends it (C2)
    attributes:
      - { name: origin, type: string, required: true, constraints: three uppercase letters }
      - { name: destination, type: string, required: true, constraints: "three uppercase letters; different from origin" }
      - { name: departureDate, type: date, required: true }
      - { name: returnDate, type: date, required: false, constraints: "absent means one way; on or after departureDate" }
      - { name: adults, type: integer, required: true, min: 1, max: 9 }
      - { name: children, type: integer, required: false, default: 0, min: 0 }
      - { name: infants, type: integer, required: false, default: 0, min: 0, constraints: not greater than adults }
      - { name: cabin, type: string, required: true, allowed_values: [ECONOMY, PREMIUM_ECONOMY, BUSINESS, FIRST] }
      - { name: preferredCurrency, type: string, required: false, constraints: "ISO 4217; a hint" }
    constraints:
      - adults + children + infants is at most 9

  - name: ProviderOffer
    kind: value object
    description: One Ignav itinerary in the common model (C2)
    attributes:
      - { name: providerOfferId, type: string, required: true, unique: within one answer, constraints: "fingerprint of the itinerary, see BR3.4; at most 256 printable ASCII characters" }
      - { name: price, type: Money, required: true, constraints: "greater than 0; taken as the total for all passengers and all slices" }
      - { name: bookingType, type: string, required: true, allowed_values: [REDIRECT] }
      - { name: bookingToken, type: string, required: true, constraints: "new optional C2 field, always filled by this adapter; Ignav's token exactly as received; 1 to 2048 printable ASCII characters" }
      - { name: slices, type: list of Slice, required: true, min: 1, max: 2, constraints: outbound first }
    constraints:
      - bookingLink is never filled by this adapter, because Ignav's search answer has none

  - name: Slice
    kind: value object
    description: One direction of the trip, same shape as C1
    attributes:
      - { name: origin, type: string, required: true, constraints: departure airport of the first segment }
      - { name: destination, type: string, required: true, constraints: arrival airport of the last segment }
      - { name: durationMinutes, type: integer, required: true, min: 1 }
      - { name: stops, type: integer, required: true, constraints: number of segments minus 1 }
      - { name: segments, type: list of Segment, required: true, min: 1 }

  - name: Segment
    kind: value object
    description: One flight, same shape as C1
    attributes:
      - { name: carrier, type: string, required: true, constraints: marketing carrier code }
      - { name: carrierName, type: string, required: false }
      - { name: flightNumber, type: string, required: true, constraints: carrier code followed by the number }
      - { name: origin, type: string, required: true }
      - { name: destination, type: string, required: true }
      - { name: departure, type: local date and time, required: true }
      - { name: arrival, type: local date and time, required: true }
      - { name: aircraft, type: string, required: false }

  - name: Money
    kind: value object
    description: Amount and currency
    attributes:
      - { name: amount, type: decimal, required: true, constraints: "never floating point, also while reading Ignav's number" }
      - { name: currency, type: string, required: true, constraints: ISO 4217 code }

  # Booking link, adapter side
  - name: LinkCandidate
    kind: value object
    description: One link Ignav offers for an itinerary
    attributes:
      - { name: legs, type: list of string, required: true, allowed_values: [OUTBOUND, INBOUND], constraints: directions covered by one purchase }
      - { name: sellerType, type: string, required: false, allowed_values: [AIRLINE, AGENCY] }
      - { name: precision, type: string, required: false, allowed_values: [EXACT_FLIGHT, SEARCH_RESULTS] }
      - { name: price, type: Money, required: false }
      - { name: address, type: string, required: true, constraints: may come without a scheme }

  - name: BookingLinkRequest
    kind: value object
    description: What search-service sends for one lookup (C2), filled from the stored offer
    attributes:
      - { name: bookingToken, type: string, required: true, constraints: 1 to 2048 printable ASCII characters }
      - { name: slices, type: integer, required: true, min: 1, max: 2, constraints: "directions of the trip; 2 means the link must cover outbound and inbound" }

  - name: BookingLinkResult
    kind: value object
    description: The answer to one link lookup, in C2 and in C1
    attributes:
      - { name: available, type: boolean, required: true }
      - { name: bookingLink, type: absolute web address, required: false, constraints: "secure address only; present exactly when available is true" }
      - { name: realCall, type: boolean, required: true, constraints: C2 only; never sent to the browser }

  # Kept by search-service
  - name: StoredLink
    kind: entity
    description: The result of one link lookup, so that a repeated press makes no call (Q1)
    attributes:
      - { name: searchFingerprint, type: string, required: true, references: StoredResult.key }
      - { name: providerOfferId, type: string, required: true, references: ProviderOffer.providerOfferId }
      - { name: storingId, type: string, required: true, references: StoredResult.storingId }
      - { name: available, type: boolean, required: true }
      - { name: bookingLink, type: absolute web address, required: false }
      - { name: expiresAt, type: instant, required: true, constraints: the expiresAt of its StoredResult }
    constraints:
      - searchFingerprint and providerOfferId together are unique
      - It applies only when its storingId equals that of the StoredResult read with it; otherwise it is treated as absent
      - The owner command that clears stored results also removes every StoredLink and LookupClaim
      - A failed lookup is never stored
    relationships:
      - { to: StoredResult, cardinality: many to one, direction: StoredLink belongs to StoredResult }

  - name: LookupClaim
    kind: entity
    description: Marks that a lookup for one offer is running, or how it just ended, so that presses at the same time make one call and get the same answer
    attributes:
      - { name: storingId, type: string, required: true, references: StoredResult.storingId }
      - { name: providerOfferId, type: string, required: true }
      - { name: state, type: string, required: true, allowed_values: [RUNNING, PAUSED, GONE, FAILED, NOT_STARTED], constraints: "NOT_STARTED means the lookup ended before any call, because no reservation could be made or too many calls were running" }
      - { name: holder, type: string, required: true, constraints: new for every press }
      - { name: expiresAt, type: instant, required: true, constraints: "RUNNING: longer than the whole press may take; any other state: 5 s after the lookup ended" }
    constraints:
      - storingId and providerOfferId together are unique, so there is at most one per offer at any moment
      - Only its holder changes or removes it; it disappears by itself when the holder stopped

  - name: StoredResult
    kind: entity
    description: U2's stored search; it now identifies each storing and its end, and each stored offer keeps its bookingToken
    attributes:
      - { name: storingId, type: string, required: true, unique: true, constraints: new every time a search is stored }
      - { name: expiresAt, type: instant, required: true, constraints: kept inside the entry so that a StoredLink can end with it }
      - { name: formatVersion, type: integer, required: true, constraints: "raised by this Unit; an entry with an older version is treated as absent" }
    constraints:
      - At most 200 offers (BR3.8), so that with the longest tokens an entry stays under the existing limit of 1 MB
```

## Summary

- **CallMode** is the safety switch: one value decides both the address and what the adapter reports.
- **ProviderOffer** gains `bookingToken` in C2. It is separate from `providerOfferId` because Ignav's token has no documented length and changes between searches. The token stays between the adapter and `search-service`; the browser never sees it.
- **StoredLink** and **LookupClaim** are the only new stored data. Both disappear by themselves and neither affects the usage counters.
- `Reservation` and `UsageCounter` from U2 are used as they are, for searches and links alike.

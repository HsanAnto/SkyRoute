# Entities - u1-walking-skeleton

Inputs: `inception/units-generation/unit-of-work.md` (U1), `inception/domain-design/components.md` (WebApp, ApiGateway, SearchService, IgnavAdapter), `inception/contract-design/contract-summary.md` (C1, C2, C8), `functional-design-questions.md` Q1 to Q3.

The walking skeleton has no persistent business data. Its entities are the request-scoped values that cross the slice and the stub data it returns. Shapes follow the C1 and C2 contracts; the stub fills only what the skeleton shows.

```yaml
entities:
  - name: CorrelationId
    kind: value object
    description: Identifier that ties one user action to every hop, log line and span (FR16.1, C8)
    attributes:
      - name: value
        type: string
        required: true
        constraints: lowercase canonical UUID form (8-4-4-4-12 hexadecimal); compared case-insensitively
    constraints:
      - Created by the WebApp per call; kept by the ApiGateway only when well formed, otherwise replaced (Q2)
      - Immutable for the life of one request

  - name: TraceContext
    kind: value object
    description: Distributed trace identity carried from the browser to the adapter (Q1)
    attributes:
      - name: traceId
        type: string
        required: true
        constraints: 32 hexadecimal characters, not all zeros
      - name: parentSpanId
        type: string
        required: true
        constraints: 16 hexadecimal characters, not all zeros
      - name: sampled
        type: boolean
        required: true
        default: true
    constraints:
      - Started by the WebApp; a missing or invalid context at the gateway starts a new trace there

  - name: StubSearchRequest
    kind: value object
    description: The fixed search the skeleton page sends; a subset of C1 SearchRequest
    attributes:
      - { name: origin, type: string, required: true, allowed_values: [BOG] }
      - { name: destination, type: string, required: true, allowed_values: [MAD] }
      - { name: departureDate, type: date, required: true, constraints: today plus 30 days }
      - { name: passengers, type: Passengers, required: true, default: "1 adult" }
      - { name: cabin, type: string, required: true, allowed_values: [ECONOMY] }
      - { name: currency, type: string, required: true, allowed_values: [USD] }

  - name: StubOffer
    kind: value object
    description: One offer returned by the WireMock Ignav stand-in and mapped to the C1 Offer shape
    attributes:
      - { name: offerId, type: string, required: true, unique: true, constraints: "prefix stub_" }
      - { name: provider, type: string, required: true, allowed_values: [IGNAV] }
      - { name: itineraryKey, type: string, required: true }
      - { name: price, type: Money, required: true }
      - { name: bookingType, type: string, required: true, allowed_values: [REDIRECT] }
      - { name: slices, type: list of Slice, required: true, min: 1, max: 1 }
    constraints:
      - Exactly two stub offers per successful stub search (mockups S0)
      - The label STUB is shown with every offer on S0

  - name: Money
    kind: value object
    description: Amount and currency (team practice)
    attributes:
      - { name: amount, type: decimal string, required: true, constraints: "up to 2 decimals; never floating point" }
      - { name: currency, type: string, required: true, constraints: ISO 4217 code }

  - name: StubSearchResult
    kind: value object
    description: The C1 SearchResult answered by the stub search-service
    attributes:
      - { name: searchId, type: string, required: true }
      - { name: status, type: string, required: true, allowed_values: [COMPLETE] }
      - { name: providers, type: list of ProviderStatus, required: true, min: 1, max: 1 }
      - { name: offers, type: list of StubOffer, required: true, min: 2, max: 2 }

  - name: ProviderStatus
    kind: value object
    attributes:
      - { name: provider, type: string, required: true, allowed_values: [IGNAV] }
      - { name: status, type: string, required: true, allowed_values: [OK, ERROR, TIMEOUT] }
      - { name: offers, type: integer, required: true, min: 0 }
      - { name: latencyMs, type: integer, required: false, min: 0 }

  - name: Problem
    kind: value object
    description: RFC 9457 error answer (C1 Problem)
    attributes:
      - { name: type, type: string, required: true, allowed_values: [/problems/no-provider-available, /problems/validation, /problems/not-found] }
      - { name: title, type: string, required: true }
      - { name: status, type: integer, required: true }
      - { name: detail, type: string, required: false }
      - { name: correlationId, type: CorrelationId, required: true }

  - name: ServiceHealth
    kind: value object
    description: Health answer of every backend service built from the template (AC1.2.2)
    attributes:
      - { name: status, type: string, required: true, allowed_values: [UP, DOWN] }

relationships:
  - StubSearchResult 1 -> 2 StubOffer (contains)
  - StubSearchResult 1 -> 1 ProviderStatus (contains)
  - StubOffer 1 -> 1 Money (price)
  - every request 1 -> 1 CorrelationId (carries)
  - every request 1 -> 1 TraceContext (carries)
  - Problem 1 -> 1 CorrelationId (names)
```

## Summary

- `CorrelationId` and `TraceContext` are the two identities every hop carries; the first is the user-visible handle on S0, the second links the spans in Jaeger.
- `StubSearchRequest`, `StubSearchResult`, `StubOffer`, `ProviderStatus` and `Money` are the C1 shapes reduced to what S0 sends and shows. U2 replaces the stub with the full model.
- `Problem` is the C1 error shape; the skeleton raises only `no-provider-available` in normal use.
- `ServiceHealth` is the template's health answer.

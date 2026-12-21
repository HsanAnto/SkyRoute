# Architecture Decisions - Domain Design

Upstream inputs: `components.md` (catalogue), `domain-design-questions.md` (answers Q1 to Q5), `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md` (defaults D1 to D8), project ADRs 0001 to 0006 in `docs/adr/`. These ADRs are scoped to this intent; when the intent's single documentation update runs at the end of Inception, ADR-003 and ADR-004 become candidate project ADRs in `docs/adr/` because they refine `docs/05-flows.md` and `docs/02-architecture.md`.

| ADR | Title | Status | Date |
| --- | --- | --- | --- |
| ADR-001 | MVP component set follows the documented services | Accepted | 2026-12-21 |
| ADR-002 | SearchService enforces provider quotas | Accepted | 2026-12-21 |
| ADR-003 | Hold expiry split between SkyRouteAir and BookingService, with a 10 min 30 s seat hold | Accepted | 2026-12-21 |
| ADR-004 | Public seat map routed directly to SkyRouteAir | Accepted | 2026-12-21 |
| ADR-005 | Currency conversion in SearchService and BookingService | Accepted | 2026-12-21 |
| ADR-006 | Idempotency records and outbox owned per service | Accepted | 2026-12-21 |

---

## ADR-001: MVP component set follows the documented services

**Context**: `docs/02-architecture.md` lists eleven services; phases 0 to 3 need eight of them. ADR 0001 fixes one service per responsibility and one database per service, and the project correction keeps the target architecture at full complexity. The open question was whether any MVP pieces should be merged to save effort, for example holding seats inside BookingService.

**Decision**: The catalogue has eight components: WebApp, ApiGateway, SearchService, IgnavAdapter, SerpApiAdapter, SkyRouteAir, BookingService and PaymentService, one per documented service. NotificationService, PriceAlertService and the Duffel adapter wait for phase 4. The phase 0 stubs are early versions of SearchService and IgnavAdapter.

**Consequences**:
- Positive: matches the documentation and the learning goal; each component owns its data; SkyRouteAir can be replaced by a real airline behind the same contract.
- Negative: more processes on a 16 GB machine (mitigated by the 384 MB heap cap, NFR16) and more network calls in the booking saga.
- Security: only ApiGateway is reachable from the browser; provider keys live only in the adapters' environment; card data stays inside PaymentService.

**Alternatives Rejected**:
- Seat holds inside BookingService: removes a network hop, but puts airline inventory in the booking database, breaks ADR 0002 (SkyRoute Air is a provider like the others) and hides the cross-service consistency the project is meant to teach.
- One generic adapter for all providers: fewer services, but every provider change touches the shared code and one provider's failure or key leak affects the others.

## ADR-002: SearchService enforces provider quotas

**Context**: Ignav's allowance is a one-time lifetime total, SerpApi's is monthly, and each real provider has a daily cap (FR4.2 to FR4.5, NFR17). A skipped provider must still appear as `SKIPPED_QUOTA` in the search answer, and only successful real calls count. Answer Q1.

**Decision**: SearchService keeps the lifetime, monthly and daily counters in its Redis and checks them before calling a provider, skipping it at 90 percent of the total or at the daily cap. Each adapter answer carries a flag saying whether the call was real or served by WireMock; SearchService counts a call only when it was real and successful. Cache hits never reach an adapter.

**Consequences**:
- Positive: one place decides who is called, so the skip happens before any network call; the status strip and metrics read from the same counters.
- Negative: a counter lost in Redis would allow extra real calls; Redis persistence and a manual counter reset procedure are needed (NFR Requirements).
- Security: an adapter cannot be called around the quota from the browser, because only SearchService calls adapters and adapters are not routed by the gateway.

**Alternatives Rejected**:
- Each adapter counts and refuses: the adapter would need its own store and still be called (one network hop) to say "skipped"; counters would be spread across services.

## ADR-003: Hold expiry split between SkyRouteAir and BookingService, with a 10 min 30 s seat hold

**Context**: A hold lasts 10 minutes (FR10.4); a payment that started before expiry may finish within 30 seconds (D2, answer to story Q4); a seat with an expired hold can be held again even before a job runs (FR10.4); holds use a single conditional update (project rule). Answers Q2 and Q5.

**Decision**: SkyRouteAir stores `heldUntil` on each held seat, set to 10 minutes 30 seconds after the hold. A seat can be held when it is free or its `heldUntil` has passed, by one conditional update. BookingService stores the booking's own `holdExpiresAt` at 10 minutes and runs the expiry job: a booking with no payment in progress moves to `EXPIRED` at 10 minutes and its seats are released at once; a booking in `PAYMENT_PENDING` gets up to 30 seconds more, and if no approval arrives by then it moves to `EXPIRED` and its seats are released.

**Consequences**:
- Positive: nobody can take a seat while its payment is finishing, so the D2 case "seat taken meanwhile, payment refunded" no longer happens; an expired seat is free for others even if the job is late; no extra call before each payment.
- Negative: if BookingService is down, an unpaid hold keeps its seats for 30 seconds longer than 10 minutes; two clocks must agree, so both use server UTC time and BookingService treats SkyRouteAir's answer as the authority on seat state.
- Security: none beyond existing rules; seat release is an internal call only.
- Superseded detail: in stories.md, D2 and AC4.8.4 describe a seat being taken during the grace; Functional Design follows this ADR instead, and the end-of-Inception documentation update records it in `docs/05-flows.md`.

**Alternatives Rejected**:
- Only BookingService keeps time: a seat stays held whenever BookingService fails to release it, which breaks "an expired seat can be held again before any job runs".
- Only SkyRouteAir keeps time: BookingService would not know its booking expired until its next call, so My bookings and the checkout could show stale states.
- Extend the hold when payment starts: tighter seat use, but one more call and failure case before every payment (answer Q5).

## ADR-004: Public seat map routed directly to SkyRouteAir

**Context**: The seat map is public and readable before sign-in (FR10.1, wireframes Q4); holds and bookings must go through BookingService (ADR 0006). Answer Q3.

**Decision**: ApiGateway routes `GET /api/v1/flights/{flightId}/seats` to SkyRouteAir as a public, read-only route. Every other SkyRouteAir operation (search, hold, release, ticket) is internal and not routed by the gateway.

**Consequences**:
- Positive: no pass-through code in BookingService; the seat map stays available when BookingService is down.
- Negative: SkyRouteAir's seat-map response becomes part of the public API, so its contract is versioned under `/api/v1` and owned in `contracts/`.
- Security: the route is GET-only; the gateway rejects other methods on it; rate limiting applies as for search.

**Alternatives Rejected**:
- BookingService exposes the seat map: one fewer public route into a provider, at the cost of a pass-through endpoint and a dependency of a public read on the booking component.

## ADR-005: Currency conversion in SearchService and BookingService

**Context**: Prices are shown in USD, EUR or COP with fixed rates, marked approximate when converted (FR3.6); SkyRoute Air prices in USD and its total is converted at hold time (D6). Answer Q4.

**Decision**: Adapters and SkyRouteAir return prices in their own currency. SearchService converts search results; BookingService converts the SkyRoute Air total when the hold answers. Both read the same fixed-rate configuration file, mounted read-only; amounts are decimal values, never floating point.

**Consequences**:
- Positive: adapters stay thin translations of their provider; one rate file means search and booking show the same converted total.
- Negative: two services contain conversion code (small, tested in each); the rate file must be deployed to both.
- Security: none; no personal data involved.

**Alternatives Rejected**:
- Conversion in every adapter: each adapter would need the rates, and SkyRouteAir's hold total would still need converting in BookingService.

## ADR-006: Idempotency records and outbox owned per service

**Context**: Booking and payment mutations require an `Idempotency-Key` (project rule, FR11.2); events go through a transactional outbox (project rule, FR13.1); services never share a database or domain code (project rules).

**Decision**: BookingService owns `BookingIdempotencyRecord` and `OutboxEvent` in its database; PaymentService owns `PaymentIdempotencyRecord` in its own. Each service implements idempotency in its own code. Calls from BookingService to SkyRouteAir use the booking ID as the idempotency key.

**Consequences**:
- Positive: each record lives in the same transaction as the change it protects; no shared library.
- Negative: similar idempotency code exists in two services (accepted by the no-shared-domain-code rule).
- Security: idempotency records store responses; they must not contain card numbers (PaymentService stores only the last four digits) or personal data beyond what the booking itself holds.

**Alternatives Rejected**:
- A shared idempotency library or a shared store: breaks the rules on shared domain code and shared databases.

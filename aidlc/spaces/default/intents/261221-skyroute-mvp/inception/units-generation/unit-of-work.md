# Units of Work - SkyRoute MVP

Upstream inputs: `inception/domain-design/components.md` (8 components) and `decisions.md` (ADR-001 to ADR-006), `inception/requirements-analysis/requirements.md`, `inception/user-stories/stories.md` (US1.1 to US4.14), `inception/refined-mockups/mockups.md` (screens S0 to S7) and `interaction-spec.md`, team practices (walking skeleton, testing posture, Compose-only environment). Answers: `units-generation-questions.md` Q1 (by phase and service), Q2 (contracts inside each Unit), confirmed summary.

Deployment model for every service Unit: standalone container in the Docker Compose stack (`infra/docker-compose/`, profile `apps`), one database per service where it owns data (ADR 0001). UI Units are part of the single Angular application served as one container. There is no cloud deployment in this intent.

Repository: the single monorepo (ADR 0004); "Likely folders" below are guides, not limits.

## Units

| Unit ID | Directory | Phase | Kind | Components | Complexity |
| --- | --- | --- | --- | --- | --- |
| U1 | u1-walking-skeleton | 0 | (none: full matrix) | WebApp, ApiGateway, SearchService (stub), IgnavAdapter (stub) | L |
| U2 | u2-search-service | 1 | service | SearchService | L |
| U3 | u3-provider-ignav | 1 | service | IgnavAdapter | M |
| U4 | u4-search-ui | 1 | ui | WebApp | M |
| U5 | u5-provider-serpapi | 2 | service | SerpApiAdapter | M |
| U6 | u6-skyroute-air-search | 2 | service | SkyRouteAir | M |
| U7 | u7-multi-provider-search | 2 | service | SearchService | L |
| U8 | u8-comparison-ui | 2 | ui | WebApp | L |
| U9 | u9-skyroute-air-inventory | 3 | service | SkyRouteAir, ApiGateway (one route) | L |
| U10 | u10-payment-service | 3 | service | PaymentService | M |
| U11 | u11-booking-service | 3 | service | BookingService, ApiGateway (JWT routes) | XL |
| U12 | u12-booking-ui | 3 | ui | WebApp | XL |

Rules for every Unit:
- Contract first: a Unit writes or updates the OpenAPI or JSON Schema files it provides in `contracts/` before its code (project rule; Q2). Contract Design fixes their content.
- Each service Unit adds or updates its Compose service (384 MB heap cap), its README and its `ci-<service>.yml`, and its ArchUnit, JaCoCo (domain 80%, service 70%) and Spotless checks.
- Each UI Unit extends the Playwright suite run by `e2e.yml` and keeps axe free of serious or critical issues.
- Each Unit that introduces a new concept adds its `docs/learning/` note and spike first (project correction on the learning plan).
- A finished Unit keeps its built work; a later Unit that extends the same service is a new Unit (U7 extends U2's search-service; U9 extends U6's skyroute-air).

---

## U1. u1-walking-skeleton

**Description**: The thin end-to-end slice of phase 0 and the foundation every later Unit builds on.

**Responsibilities**:
- Docker Compose stack with PostgreSQL, Redis, Keycloak, LocalStack, Mailpit, and the optional observability profile (Prometheus, Grafana, Jaeger).
- Backend service template: hexagonal layout, Actuator health, JSON logs, OpenTelemetry, profiles `local`, `test`, `aws`, ArchUnit, JaCoCo, Spotless.
- `api-gateway`: routing of `/api/v1/**`, CORS for the frontend origin only, `X-Correlation-Id` creation and propagation.
- Frontend shell (screen S0): header, footer text, routing, skip link, theme (light and dark), the skeleton check page showing the correlation ID.
- Stub `search-service` endpoint `POST /api/v1/searches` and stub `provider-ignav` backed only by WireMock; first versions of the public search contract and internal provider contract.
- CI: `ci-api-gateway.yml`, `ci-search-service.yml`, `ci-provider-ignav.yml`, `ci-frontend.yml`, `e2e.yml`, `gitleaks`, SonarCloud, Dependabot, Trivy.

**Deployment model**: standalone containers (gateway, search stub, Ignav stub, frontend) plus infrastructure containers.

**Implementation notes**: The skeleton is verified by `docker compose up`, a request from S0 through the gateway and search to the adapter, and one Jaeger trace with one correlation ID (team practices). It builds no phase-1 feature beyond the stubs.

**Likely folders**: `infra/docker-compose/`, `services/api-gateway/`, `services/search-service/`, `services/provider-ignav/`, `frontend/`, `contracts/`, `.github/workflows/`, `docs/learning/`.

## U2. u2-search-service

**Description**: The real `search-service` for one provider (phase 1).

**Responsibilities**: search request validation (FR3.1, FR3.7); airport list and lookup (FR2.1, FR2.2); calling the provider through the internal provider contract with a 3 s budget; result cache for 30 minutes keyed by provider, route, dates, passengers, cabin and currency (FR3.5, D7); quota counters (lifetime, monthly, daily cap) and `SKIPPED_QUOTA` (FR4.2 to FR4.5, ADR-002); currency conversion with the fixed rates (FR3.6, ADR-005); the public search answer with provider status. Owns the public search and airport contracts and the internal provider contract v1.

**Deployment model**: standalone; Redis for cache and counters.

**Implementation notes**: test-first for validation, quota and conversion logic (team practices). Real provider calls never happen in tests.

**Likely folders**: `services/search-service/`, `contracts/public/search`, `contracts/internal/provider`.

## U3. u3-provider-ignav

**Description**: The real Ignav adapter (phase 1).

**Responsibilities**: mapping the internal provider contract to the Ignav API and back; WireMock by default in `local` and `test`, real calls only when switched on (FR4.1); the real-call flag in every answer (ADR-002); booking links (FR4.6, FR7.1); provider errors mapped to contract error kinds; API key from the environment only.

**Deployment model**: standalone, stateless.

**Implementation notes**: test-after (adapter layer, team practices); WireMock stubs recorded from the Ignav documentation, never from live calls in CI.

**Likely folders**: `services/provider-ignav/`.

## U4. u4-search-ui

**Description**: Search and basic results screens (phase 1).

**Responsibilities**: screen S1 (airport autocomplete, trip type, dates, passenger picker, cabin, currency, validation) and the phase-1 part of S2 (header line, result cards, "Book on Ignav", "Show more", loading with the 2 s message, empty, error and all-quota states); search kept in the page address; the formatting pipes (dates, times, durations, money).

**Deployment model**: part of the frontend container.

**Implementation notes**: Playwright search flow; Vitest component tests; axe.

**Likely folders**: `frontend/src/app/search/`, `frontend/src/app/results/`, `frontend/src/app/shared/`.

## U5. u5-provider-serpapi

**Description**: The SerpApi Google Flights adapter (phase 2).

**Responsibilities**: same rules as U3 for SerpApi: contract mapping, WireMock by default, real-call flag, booking links, errors, key from the environment.

**Deployment model**: standalone, stateless.

**Likely folders**: `services/provider-serpapi/`.

## U6. u6-skyroute-air-search

**Description**: The `skyroute-air` service with schedules, pricing and provider search (phase 2).

**Responsibilities**: routes across the 15 airports, generated daily flights, pricing by base fare times load factor times advance-purchase factor in USD (FR8.1); the internal provider search contract; chaos latency and error rate from environment variables (FR8.3); its own database `skyroute_air` with Flyway.

**Deployment model**: standalone; PostgreSQL `skyroute_air`.

**Likely folders**: `services/skyroute-air/`.

## U7. u7-multi-provider-search

**Description**: `search-service` extended to three providers (phase 2).

**Responsibilities**: parallel fan-out to Ignav, SerpApi and SkyRoute Air with a budget of 12.3 s for Ignav and 4 s for each other, retry only after a fast failure, inside the gateway limit of 13.5 s (FR3.2, D1; corrected 2026-12-22); circuit breaker per provider; `COMPLETE`, `PARTIAL`, all-failed `503` and all-quota answers (FR3.3, FR3.4, D4); SkyRoute Air never cached; grouping by itinerary fingerprint (FR5.1); Cheapest, Fastest and Best tags with configurable weights (FR5.2, FR5.3); deterministic ordering (FR5.4); per-provider metrics (FR16.3); k6 search test with one provider failing (NFR1).

**Deployment model**: standalone (same service as U2).

**Implementation notes**: test-first for partial results (protected behavior, team practices).

**Decided on 2026-12-28 (Functional Design, Q1)**: one answer for each search in phase 2, when every provider has finished or reached its limit. Showing the results of faster providers first stays an optional story of phase 4 (F4-6). The question was raised by the owner on 2026-12-22.

**Added on 2026-12-28 (Functional Design, Q2 to Q4)**: F2-10, calls already used, in `search-service`; and F2-11, the whole search time by trip type, measured in `api-gateway`.

**Likely folders**: `services/search-service/`, `services/api-gateway/`, `tests/load/`, `infra/docker-compose/`.

## U8. u8-comparison-ui

**Description**: The complete results screen (phase 2).

**Responsibilities**: S2 complete: tags, filters (stops, airline, departure time, price, duration), sorting, "Available on N sites", provider status strip with the partial line, all-failed and empty-after-filters states, filters as side drawer (tablet) and bottom sheet (phone); "Select seat" on SkyRoute Air offers (navigation only).

**Deployment model**: part of the frontend container.

**Likely folders**: `frontend/src/app/results/`.

## U9. u9-skyroute-air-inventory

**Description**: Seats, holds and tickets in `skyroute-air` (phase 3).

**Responsibilities**: seat maps per aircraft type with seat types and surcharges (FR8.2, FR10.1); the public read-only route `GET /api/v1/flights/{flightId}/seats` in the gateway (ADR-004); all-or-nothing holds in one transaction with a single conditional update per seat and `heldUntil` of 10 minutes 30 seconds (FR10.3, ADR-003); release; ticketing with a 6-character PNR (FR11.4); idempotency of hold, release and ticket by booking ID (ADR-006); the 50-thread concurrency test (NFR5).

**Deployment model**: standalone (same service as U6).

**Implementation notes**: test-first for seat concurrency (protected behavior).

**Likely folders**: `services/skyroute-air/`, `services/api-gateway/`.

## U10. u10-payment-service

**Description**: Simulated payments (phase 3).

**Responsibilities**: test-card decisions (FR12.1); `Idempotency-Key` handling (FR11.2); storing only the last four digits and the brand (FR12.4); simulated refunds (FR12.6); its own database `payment`.

**Deployment model**: standalone; PostgreSQL `payment`.

**Likely folders**: `services/payment-service/`.

## U11. u11-booking-service

**Description**: Booking lifecycle and saga (phase 3).

**Responsibilities**: booking state machine and saga with compensation (FR11.1, FR11.3, ADR 0006); passenger validation including age bands (FR3.7, FR14.1, D3); holds through SkyRoute Air and conversion of its total (ADR-005, D6); direct payment calls, declines, the 3-attempt rule and timeouts (FR12.2, FR12.3, FR12.5); expiry job with the 30 s grace (FR10.4, ADR-003); `Idempotency-Key` on create and pay (FR11.2); outbox and publisher to the SNS booking-events topic (FR13.1 to FR13.3); My bookings, cancel and delete-my-data APIs (FR15.1 to FR15.3); JWT-protected gateway routes and own-bookings rule (FR9.2, FR9.3); the Keycloak realm import with the 8-character password policy; k6 hold test (NFR3).

**Deployment model**: standalone; PostgreSQL `booking`; SNS on LocalStack.

**Implementation notes**: test-first for the state machine, idempotency and outbox (protected behaviors).

**Likely folders**: `services/booking-service/`, `services/api-gateway/`, `infra/keycloak/`, `tests/load/`.

## U12. u12-booking-ui

**Description**: Seat selection, checkout, confirmation and My bookings (phase 3).

**Responsibilities**: S3 seat map with the traveler list, price-change dialog and conflict message; S4 sign-in and sign-up through Keycloak with the SkyRoute login theme and the return to S3 with seats kept; S5 checkout with birth-date fields, hold timer, Pay button and payment states; S6 confirmation; S7 My bookings with cancel and delete-my-data dialogs; session-expiry return to checkout (FR9.4); Playwright booking flow.

**Deployment model**: part of the frontend container; the login theme is mounted into Keycloak.

**Likely folders**: `frontend/src/app/booking/`, `frontend/src/app/my-bookings/`, `infra/keycloak/themes/`.

## Screens and their Units

| Screen | Unit |
| --- | --- |
| S0 skeleton page and app shell | U1 |
| S1 Search | U4 |
| S2 Results, phase 1 part | U4 |
| S2 Results, complete | U8 |
| S3 to S7 and the login theme | U12 |

## Assumptions & Open Questions

- The order in which Units are built is decided in Delivery Planning.
- The documentation update at the end of Inception is not a Unit; it is done before Construction starts (scope decision).

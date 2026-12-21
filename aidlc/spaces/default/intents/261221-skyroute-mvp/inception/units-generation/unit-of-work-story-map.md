# Unit Story Map - SkyRoute MVP

Upstream inputs: `inception/user-stories/stories.md` (US1.1 to US4.14), `unit-of-work.md` (U1 to U12), `inception/refined-mockups/mockups.md` (screens), answers in `units-generation-questions.md`. Every Unit named on a row traces that row's acceptance criteria in its Functional Design.

## Story to Unit

| Story | Units | Directories |
| --- | --- | --- |
| US1.1 | U1 | u1-walking-skeleton |
| US1.2 | U1 | u1-walking-skeleton |
| US1.3 | U1 | u1-walking-skeleton |
| US1.4 | U1 | u1-walking-skeleton |
| US2.1 | U2; U4 | u2-search-service; u4-search-ui |
| US2.2 | U2; U4 | u2-search-service; u4-search-ui |
| US2.3 | U4; U2 | u4-search-ui; u2-search-service |
| US2.4 | U3; U4 | u3-provider-ignav; u4-search-ui |
| US2.5 | U2; U4 | u2-search-service; u4-search-ui |
| US2.6 | U2; U3; U4 | u2-search-service; u3-provider-ignav; u4-search-ui |
| US2.7 | U2; U7 | u2-search-service; u7-multi-provider-search |
| US3.1 | U7; U5; U6 | u7-multi-provider-search; u5-provider-serpapi; u6-skyroute-air-search |
| US3.2 | U7; U8 | u7-multi-provider-search; u8-comparison-ui |
| US3.3 | U7; U8 | u7-multi-provider-search; u8-comparison-ui |
| US3.4 | U7; U8 | u7-multi-provider-search; u8-comparison-ui |
| US3.5 | U7; U8 | u7-multi-provider-search; u8-comparison-ui |
| US3.6 | U8 | u8-comparison-ui |
| US3.7 | U8 | u8-comparison-ui |
| US3.8 | U8; U7 | u8-comparison-ui; u7-multi-provider-search |
| US3.9 | U8; U7 | u8-comparison-ui; u7-multi-provider-search |
| US3.10 | U6 | u6-skyroute-air-search |
| US3.11 | U7 | u7-multi-provider-search |
| US4.1 | U12; U11 | u12-booking-ui; u11-booking-service |
| US4.2 | U9; U12 | u9-skyroute-air-inventory; u12-booking-ui |
| US4.3 | U9; U11; U12 | u9-skyroute-air-inventory; u11-booking-service; u12-booking-ui |
| US4.4 | U11; U12 | u11-booking-service; u12-booking-ui |
| US4.5 | U10; U11; U12 | u10-payment-service; u11-booking-service; u12-booking-ui |
| US4.6 | U11; U10; U12 | u11-booking-service; u10-payment-service; u12-booking-ui |
| US4.7 | U10; U11; U12 | u10-payment-service; u11-booking-service; u12-booking-ui |
| US4.8 | U11; U9; U12 | u11-booking-service; u9-skyroute-air-inventory; u12-booking-ui |
| US4.9 | U11; U9; U12 | u11-booking-service; u9-skyroute-air-inventory; u12-booking-ui |
| US4.10 | U11; U12 | u11-booking-service; u12-booking-ui |
| US4.11 | U11; U10; U9; U12 | u11-booking-service; u10-payment-service; u9-skyroute-air-inventory; u12-booking-ui |
| US4.12 | U11; U12 | u11-booking-service; u12-booking-ui |
| US4.13 | U12; U11 | u12-booking-ui; u11-booking-service |
| US4.14 | U11 | u11-booking-service |

No story maps only to `library`, `spec` or `packaging` Units; every story names a service or UI Unit that builds its endpoint or screen.

Notes on rows that read odd at first sight:
- US2.6 (quotas): the SerpApi monthly counter (AC2.6.3) is built generically in U2 and tested with configuration; SerpApi itself arrives in U5 (story review R-03, accepted as risk).
- US2.7: U7 adds "SkyRoute Air is never cached" (AC2.7.4) and the fully cached k6 run across providers (AC2.7.3, NFR2).

## Cross-cutting rows

| Concern | Units |
| --- | --- |
| Compose service, 384 MB heap cap, README (US1.1 AC1.1.3, AC1.1.4) | Every service Unit: U2, U3, U5, U6, U7, U9, U10, U11 |
| CI workflow, coverage floors, ArchUnit, gitleaks (US1.4) | Every service Unit adds its `ci-<service>.yml` |
| Correlation ID and traces (US1.3, FR16.1, FR16.2) | Every service Unit keeps propagation and spans |
| Accessibility and Playwright (NFR14) | U4, U8, U12 |
| Learning notes and spikes (project correction) | Every Unit introducing a new concept |

## Screens to Units

| Screen or control | Unit |
| --- | --- |
| S0 skeleton page, header, footer, skip link, theme | U1 |
| S1 search form, airport field, passenger picker, currency select | U4 |
| S2 header line, cards, Book on site, Show more, loading, empty, error, all-quota | U4 |
| S2 tags, filters, sort, sites list, status strip, partial line, drawer and sheet, Select seat | U8 |
| S3 seat map, traveler list, price-change dialog, conflict message | U12 |
| S4 sign-in return, Keycloak login theme | U12 |
| S5 checkout, birth-date field, hold timer, Pay button, payment states | U12 |
| S6 confirmation | U12 |
| S7 My bookings, cancel dialog, delete-my-data | U12 |

## Implementation order within each Unit

Every Unit follows the same order inside itself: learning note and spike for any new concept; contract files in `contracts/`; then, per the team's testing posture, failing tests first and implementation for domain logic and protected behaviors, and implementation first then tests for adapters and UI; Compose, README and CI last. Specifics:

| Unit | Inside the Unit |
| --- | --- |
| U1 | Compose infrastructure; service template; gateway; stubs; frontend shell; CI; end-to-end trace check |
| U2 | Contracts; validation; airports; provider call; cache; quotas; conversion; answer assembly |
| U3 | Mapping; WireMock mode; links; errors |
| U4 | Pipes and shared components; S1; S2 phase-1 part; Playwright search |
| U5 | Mapping; WireMock mode; links; errors |
| U6 | Database and schedules; pricing; provider search; chaos |
| U7 | Fan-out and deadline; circuit breakers; partial answers; grouping; tags and ordering; metrics; k6 |
| U8 | Status strip; tags; filters; sort; sites list; responsive drawer and sheet; Playwright comparison |
| U9 | Seat maps; concurrency test then hold; release; ticketing; gateway route |
| U10 | Test-card rules; idempotency; card data rule; refunds |
| U11 | State machine; idempotency; hold step; payment step; expiry job; outbox and publisher; queries and cancel; realm; k6 |
| U12 | S3; S4 return path and theme; S5; S6; S7; Playwright booking |

## Coverage verification

- Stories: 36 of 36 assigned (US1.1 to US1.4, US2.1 to US2.7, US3.1 to US3.11, US4.1 to US4.14).
- Units: each of U1 to U12 appears on at least one row (U1: 4 rows; U2: 6; U3: 2; U4: 6; U5: 1; U6: 2; U7: 9; U8: 8; U9: 5; U10: 4; U11: 13; U12: 13).
- Screens: every screen in `mockups.md` has a Unit.

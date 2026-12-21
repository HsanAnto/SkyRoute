# Cross-Unit Traceability - phase 0 (u1-walking-skeleton)

Source: `aidlc engine sensor-traceability --stage build-and-test`, run 2026-12-21.

## Verdict

**Pass for phase 0; fail for the whole intent, as expected at this point.** Every requirement and acceptance criterion assigned to `u1-walking-skeleton` is built. The uncovered IDs all belong to Units 2 to 12, which are not built yet (delivery plan Bolts B2 to B12). This pass does not hide them: the full Build and Test after the last Unit must cover them all.

## Covered (built in u1-walking-skeleton)

| ID | Covered through | Built in |
| --- | --- | --- |
| FR1.1 | AC1.1.1 to AC1.1.4 | `infra/docker-compose/docker-compose.yml`, `scripts/verify.sh`, `infra/docker-compose/README.md` |
| FR1.2 | AC1.2.1 to AC1.2.3 | `HexagonalArchitectureTest.java`, `application.yml`, `application-test.yml` (search-service) |
| FR1.3, FR1.4, FR1.6, FR16.1, FR16.2 | AC1.3.1 to AC1.3.5 | `skeleton-check-page.ts`, `CorrelationIdWebFilter.java`, `CorrelationId.java`, `IgnavProviderClientTest.java`, `GatewayRoutingIntegrationTest.java` |
| FR1.5 | AC1.4.1 to AC1.4.4 | `ci-api-gateway.yml`, `secret-scan.yml`, `services/api-gateway/pom.xml`, `ci-search-service.yml` |
| NFR9 | NFR9.1 to NFR9.8 | u1-walking-skeleton |
| NFR10 | NFR10.1, NFR10.2 | u1-walking-skeleton |
| NFR11 | NFR11.1 to NFR11.3 (and NFR11.4 to NFR11.10 in the Unit's NFR files) | u1-walking-skeleton |
| NFR12 | NFR12.1, NFR12.2 | u1-walking-skeleton |
| NFR13 | NFR13.1 to NFR13.8 | u1-walking-skeleton |
| NFR14 | NFR14.1 | u1-walking-skeleton |
| NFR15 | NFR15.1 | u1-walking-skeleton |
| NFR16 | NFR16.1 to NFR16.5 | u1-walking-skeleton |
| NFR17 | NFR17.1 | u1-walking-skeleton |

Note: NFR12.2 (static analysis) was traced to `ci-search-service.yml`; since the "one repository project" decision it runs in `.github/workflows/sonar.yml`.

## Uncovered (not built yet; owned by later Units)

| Range | Stories | Owning Units (delivery plan) |
| --- | --- | --- |
| FR2.1 to FR8.3, FR16.3, NFR1, NFR2, NFR4 | AC2.1.1 to AC3.11.2 (search, filters, comparison, quotas, caching, partial results) | Phase 1: U2 u2-search-service, U3 u3-provider-ignav, U4 u4-search-ui. Phase 2: U7 u7-multi-provider-search, U6 u6-skyroute-air-search, U5 u5-provider-serpapi, U8 u8-comparison-ui |
| FR9.1 to FR15.3, NFR3, NFR5 to NFR8 | AC4.1.1 to AC4.14.5 (sign-in, seat map, booking, payment, my bookings, events) | Phase 3: U9 u9-skyroute-air-inventory, U10 u10-payment-service, U11 u11-booking-service, U12 u12-booking-ui |

Nothing was handed off between Units: the sensor output has no `handed_off` entry, and no Unit marked a criterion `N/A` for another Unit.

## Finding for the approval gate

The uncovered IDs above are expected and are not a phase 0 defect. They stay open until their Units are built.

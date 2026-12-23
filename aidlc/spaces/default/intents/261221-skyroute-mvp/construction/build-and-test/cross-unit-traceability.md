# Cross-Unit Traceability - phase 1 (U1 to U4)

Source: `aidlc engine sensor-traceability --stage build-and-test`, run on 2026-12-22, which reads the `traceability.json` of each Unit. The inputs behind it are each Unit's `code-generation-plan.md`, `unit-test-instructions.md` and `code-summary.md`.

## Verdict

**Fail for the whole intent, as expected with 4 of 12 Units built. For the scope of phase 1, everything is built;** the tool also reports three broken references in U1's record (finding T-1), which are about the record and not about the product.

The tool traces 43 of 131 acceptance criteria as built, and lists 147 uncovered IDs in total.

## Built in phase 1

| ID | Criteria | Unit | Proven by |
| --- | --- | --- | --- |
| FR2.1, FR2.2 airports | AC2.1.1 to AC2.1.5 | U2, U4 | `AirportDirectoryTest`, `AirportControllerIntegrationTest`, `search-form.spec.ts` (jsdom), `failures.spec.ts` (browser) |
| FR3.1, FR3.7 search | AC2.2.1 to AC2.2.4 | U2, U4 | `SearchRequestValidatorTest`, `PassengersTest`, `search.spec.ts` and `keyboard.spec.ts` (browser) |
| FR3.6 currency | AC2.5.1 to AC2.5.3 | U2, U4 | `PriceConverterTest`, `offer-list.spec.ts` (jsdom) |
| FR4.1 to FR4.5 quota and store | AC2.6.1 to AC2.6.5 | U2, U3, U4 | `RedisQuotaAdapterTest`, `ProviderProfileTest`, `SearchFlightsTest`, `StartUpTest`, `failures.spec.ts` (browser), `scripts/verify.sh` |
| FR4.6, FR7.1 booking link | AC2.4.1 to AC2.4.3 | U3, U4 | `BookingLinkIntegrationTest`, `RedisBookingLinksAdapterTest`, `search.spec.ts` (browser) |
| FR6.1, FR6.2 results | AC2.3.1 to AC2.3.5 | U2, U4 | `offer-list.spec.ts` and `results-page.spec.ts` (jsdom), `search.spec.ts` (browser) |
| Stored results | AC2.7.1, AC2.7.2 | U2 | `WholeServiceTest`, `SearchKeyTest` |
| NFR1, NFR2, NFR4 | | U2, U3, U4 | `build-and-test-summary.md` |
| NFR9 to NFR15 | | U1 to U4 | `build-and-test-summary.md` |

Still built from phase 0: FR1.1, FR1.2, FR1.5 and AC1.1.1 to AC1.4.4, apart from the reference of T-1.

## Uncovered

| Range | Reason | Owner |
| --- | --- | --- |
| FR1.3, FR1.4, FR1.6, FR16.1, FR16.2, AC1.3.1, NFR16, NFR17 | Only the references of T-1 | U1's record |
| FR3.5, AC2.7.3 | Handed to U7 by U2: the same limit measured with k6. The local script gives 8 ms | U7, phase 2 |
| FR6.8 | Its first part is built in U4; the rest belongs to the comparison | U7, U8, phase 2 |
| FR16.3, AC3.11.1, AC3.11.2 | The metrics exist since U2; the check over every provider is a phase 2 story | U7, phase 2 |
| FR3.2 to FR3.4, FR5.1 to FR5.4, FR6.3 to FR6.7, FR8.1, FR8.3, AC3.1.1 to AC3.10.3 | Not built yet | Phase 2: U7, U6, U5, U8 |
| FR8.2, FR9.1 to FR15.3, NFR3, NFR5 to NFR8, AC4.1.1 to AC4.14.5 | Not built yet | Phase 3: U9, U10, U11, U12 |

AC2.7.4 (SkyRoute Air is always asked live) counts as covered in the tool because U2 marked it as not applicable. It is not built: SkyRoute Air joins the search in phase 2, and U7 has to prove it.

## Findings

### T-1. Three references of U1 point to files that phase 1 replaced

| ID | File in U1's record | Where it lives now |
| --- | --- | --- |
| AC1.3.1 | `frontend/src/app/skeleton-check/skeleton-check-page.ts` | The search and results pages; `search.spec.ts` in a browser, and `app.spec.ts` for the footer text |
| NFR16.5 | `services/search-service/.../application/SearchUseCase.java` | `SearchFlights.java`; the service keeps only read-only data in memory |
| NFR17.1 | `infra/docker-compose/wiremock/ignav/mappings/ignav-search.json` | `fares.json` and `booking-links.json` in the same folder |

The behavior is still there and tested. The three paths of U1's `traceability.json` need an update; it was not changed in this run.

### T-2. U2's record does not list its twelve observability targets

NFR11.1 to NFR11.12 of U2 are missing from its code generation `traceability.json`. They are built and tested (`TelemetryIntegrationTest`, `QuotaGaugesTest` and `RedisClientTest` of `search-service`), and the matrix of this stage covers them. Only the record is incomplete.

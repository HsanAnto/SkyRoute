# Functional Design - u1-walking-skeleton - Questions

Inputs read: `inception/units-generation/unit-of-work.md` (U1), `unit-of-work-story-map.md` (US1.1 to US1.4), `inception/user-stories/stories.md` (AC1.1.1 to AC1.4.4), `inception/requirements-analysis/requirements.md` (FR1, FR16, NFR9 to NFR13, NFR16), `inception/domain-design/components.md` (WebApp, ApiGateway, SearchService, IgnavAdapter), `inception/contract-design/contract-summary.md` (C1, C2, C8), `inception/refined-mockups/mockups.md` (S0), team and project practices.

Already settled and not asked again:
- The stub search answers the C1 shape; with the adapter down it answers `503 /problems/no-provider-available` (C1), after the 3 s provider budget (C2).
- `provider-ignav` is a real Spring service that calls a WireMock container standing in for the Ignav API; no real Ignav call in phase 0 (team practices).
- The S0 page sends one fixed request (BOG to MAD) on "Search flights" and shows the offer count, the offers and the correlation ID; the error text is "The search service did not answer. Correlation ID: ..." (mockups S0).
- Gateway CORS allows the frontend origin only (AC1.3.5); heap cap 384 MB per Spring Boot container (AC1.1.3); observability containers only in the observability profile (AC1.1.2).

## Q1. [Architect] Where the trace starts (AC1.3.2: one trace spans the frontend call, gateway, search and adapter)

A. The browser starts the trace: the frontend uses the OpenTelemetry web SDK, sends `traceparent` with each call, and exports its own span to Jaeger through an OpenTelemetry Collector container in the observability profile
B. The browser starts the trace but exports its span straight to Jaeger's OTLP HTTP endpoint (no Collector container)
C. The trace starts at the gateway; the frontend only sends `X-Correlation-Id`, and the gateway's first span stands for the frontend call
X. Other (please specify)

[Answer]: A. The browser starts the trace: the frontend uses the OpenTelemetry web SDK, sends `traceparent` with each call, and exports its own span to Jaeger through an OpenTelemetry Collector container in the observability profile

## Q2. [Architect] The correlation ID the browser sends

A. The frontend creates a UUID per call; the gateway keeps it if it is a well-formed UUID and replaces it otherwise (or when absent); the response echoes the ID the gateway used
B. The gateway always creates the ID and ignores any value from the browser; the response carries it back
C. The gateway keeps any value up to 64 characters
X. Other (please specify)

[Answer]: A. The frontend creates a UUID per call; the gateway keeps it if it is a well-formed UUID and replaces it otherwise (or when absent); the response echoes the ID the gateway used

## Q3. [Design] "My bookings" and "Sign in" in the header during phases 0 to 2 (they work only from phase 3)

A. Hidden until phase 3 delivers them
B. Shown but disabled, with a "Coming in a later phase" tooltip
C. Shown and linking to a "Not available yet" page
X. Other (please specify)

[Answer]: A. Hidden until phase 3 delivers them

## Ambiguity check

- Q1 and AC1.1.2: Jaeger and the Collector run only in the observability profile, so the trace check of AC1.3.2 runs with that profile on. Without it, the browser's span export fails quietly and the page works the same; nothing is shown to the user.
- Q1: the Collector accepts browser spans only from the frontend origin (same CORS rule as the gateway, AC1.3.5).
- Q2: the gateway also sets the trace's `correlation.id` attribute and the log field from the ID it kept, so the Jaeger search by correlation ID and the log lines agree (AC1.3.2).

## Consolidated Summary Confirmation

- Trace: the browser starts it with the OpenTelemetry web SDK, sends `traceparent` and `X-Correlation-Id`, and exports its span through an OpenTelemetry Collector to Jaeger; Collector and Jaeger run in the observability profile; a failed span export never affects the page (Q1).
- Correlation ID: the frontend makes a UUID per call; the gateway keeps a well-formed UUID and replaces anything else or a missing one; the response, every log line and every span carry the ID kept (Q2, AC1.3.2, AC1.3.3).
- Header: "My bookings" and "Sign in" are hidden until phase 3 (Q3).
- Stub search: S0 sends BOG to MAD; `search-service` (stub) calls `provider-ignav`, which calls a WireMock Ignav stand-in and answers two stub offers in the C1 shape; adapter down or slower than 3 s gives `503 /problems/no-provider-available` and the S0 error text with the correlation ID (C1, AC1.3.4).
- Gateway: routes `/api/v1/**`, CORS for the frontend origin only, correlation filter.
- Template and checks: hexagonal layout with ArchUnit, JSON logs, health `UP`, profiles `local`, `test`, `aws` with Testcontainers in `test`, JaCoCo floors 80% domain and 70% overall, 384 MB heap cap, README per service; CI with path filters, gitleaks, SonarCloud, Trivy and Dependabot.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

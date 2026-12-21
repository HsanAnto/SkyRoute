# Functional Specification - u1-walking-skeleton

Unit U1 implements stories US1.1, US1.2, US1.3 and US1.4 of `inception/user-stories/stories.md`. Inputs: `inception/units-generation/unit-of-work.md`, `inception/domain-design/components.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `inception/refined-mockups/mockups.md` (S0), `functional-design-questions.md` Q1 to Q3. `entities.md` and `rules.md` are the source of truth for data and rules; this file owns the workflows and states.

## Purpose

Prove that the frontend, the gateway, one backend service and one provider adapter connect on the local stack, with one trace and one correlation ID across them, before any real feature is built. Everything here is replaced or extended in phase 1; nothing beyond the stubs is built (team practices).

## Participants

| Participant | Role in the skeleton |
| --- | --- |
| WebApp (S0) | Shell with header and footer; skeleton check page; starts the trace and the correlation ID |
| ApiGateway | Single entry for `/api/v1/**`; CORS; correlation filter; continues the trace |
| SearchService (stub) | Answers `POST /api/v1/searches` by calling the adapter once |
| IgnavAdapter (stub) | Answers C2 `POST /internal/v1/offers/search` by calling the WireMock Ignav stand-in |
| WireMock Ignav stand-in | Returns a fixed Ignav-shaped answer with two flights |
| OpenTelemetry Collector and Jaeger | Receive spans (observability profile only) |

## Workflows

### WF1. Start the stack (US1.1)

1. The owner runs the start command in the Compose folder without profiles.
2. The core containers start; each reports healthy within 180 s (BR1.1).
3. With `--profile apps`, the gateway, search stub, adapter, WireMock stand-in and frontend start; each backend service is capped at 384 MB heap (BR1.3) and reports health `UP` (BR1.6).
4. With the observability profile, Prometheus, Grafana, Jaeger and the Collector also start (BR1.2).
5. If a container is not healthy in time, the start reports it by name and the others keep running.

### WF2. Skeleton search, happy path (US1.3)

1. The user presses "Search flights" on S0; the button is disabled and a progress indicator shows (BR3.1).
2. The WebApp creates a correlation ID and a trace context and sends the fixed search with `X-Correlation-Id` and `traceparent` (BR2.1).
3. The gateway checks CORS (BR3.5), keeps or replaces the correlation ID (BR2.2), continues the trace and routes to the search stub.
4. The search stub calls the adapter with the same correlation ID and trace (BR2.3) and a 3 s budget.
5. The adapter calls the WireMock stand-in, maps the two flights to C2 offers and answers.
6. The search stub maps them to the C1 result: status `COMPLETE`, provider IGNAV `OK` with 2 offers (BR3.3).
7. The gateway answers 200 and echoes the correlation ID (BR2.3).
8. S0 shows "2 stub offers received.", the two STUB offers and the correlation ID, inside the layout with the footer (BR3.2, BR3.6).
9. The browser exports its span; Jaeger shows one trace with four services, each span carrying `correlation.id` (BR2.5). If the export fails, nothing on the page changes (BR2.6).

### WF3. Skeleton search, adapter down or slow (US1.3 AC1.3.4)

1. Steps 1 to 4 of WF2.
2. The adapter call fails to connect, answers an error, or passes 3 s.
3. The search stub records the failed hop as an error span and answers `503 /problems/no-provider-available` with the correlation ID (BR3.4).
4. S0 shows "The search service did not answer. Correlation ID: <id>." and re-enables the button; the page is never blank.

### WF4. Request from another origin (AC1.3.5)

1. A page served from another origin calls the gateway.
2. The preflight is refused; no CORS allow header is returned (BR3.5); the browser blocks the call. The same holds for span exports to the Collector.

### WF5. Correlation ID handling (AC1.3.3)

1. A request reaches the gateway with no `X-Correlation-Id`, or with a value that is not a well-formed UUID.
2. The gateway sets a new UUID, forwards it downstream and echoes it (BR2.2, BR2.3); the dropped value is not logged.
3. Every log line of the request carries the kept ID and the trace ID (BR2.4).

### WF6. Checks on a pull request (US1.4)

1. A pull request changes files in one service folder.
2. Only that service's workflow runs, plus the secret scan (BR4.1); a frontend change runs the frontend workflow; changes under the end-to-end paths run the end-to-end workflow.
3. The service workflow builds, runs the architecture test (BR1.5), unit and container-backed tests (BR1.7), the coverage check (BR4.3), static analysis and the image scan (BR4.4).
4. Any failure, or a secret found (BR4.2), blocks the merge.

## States

### S0 skeleton check page

```mermaid
stateDiagram-v2
  [*] --> Idle
  Idle --> Searching: press Search flights
  Searching --> Results: 200 with offers
  Searching --> Failed: 503 or network error
  Results --> Searching: press Search flights
  Failed --> Searching: press Search flights
```

Text fallback: Idle to Searching on press; Searching to Results on a 200, to Failed on a 503 or network error; Results and Failed back to Searching on the next press.

| State | Shows | Button |
| --- | --- | --- |
| Idle | "Skeleton check" and the button | Enabled |
| Searching | Progress indicator, announced politely to screen readers | Disabled |
| Results | Offer count, STUB offers, correlation ID | Enabled |
| Failed | Error text with correlation ID, announced assertively | Enabled |

## Derived views

### Entity relationships (from `entities.md`)

```mermaid
erDiagram
  StubSearchResult ||--|{ StubOffer : contains
  StubSearchResult ||--|| ProviderStatus : contains
  StubOffer ||--|| Money : price
  Problem ||--|| CorrelationId : names
```

Text fallback: a StubSearchResult contains two StubOffers and one ProviderStatus; each StubOffer has a Money price; a Problem names a CorrelationId.

### Rules summary (from `rules.md`)

- Stack and template: BR1.1 to BR1.7.
- Correlation and tracing: BR2.1 to BR2.6.
- Stub search and page: BR3.1 to BR3.7.
- Checks before merge: BR4.1 to BR4.4.

## Edge cases settled

| Condition | Behavior |
| --- | --- |
| Double press of Search flights | Button disabled while searching (BR3.1); one request only |
| An older answer arriving after a newer request | Not possible on S0 (one request at a time) |
| Malformed or oversized `X-Correlation-Id` | Replaced (BR2.2) |
| Invalid `traceparent` | The gateway starts a new trace; the request still succeeds |
| Collector or Jaeger absent | Spans dropped; page unaffected (BR2.6) |
| WireMock stand-in answers malformed data | Adapter answers 502 `/problems/provider-error`; the search stub treats it as a failed hop (BR3.4) |
| First run with empty volumes | The stack starts with no prior data; no migrations in the skeleton |
| Missing setting at service start | The service stops at start-up naming the missing key |

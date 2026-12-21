# Frontend Components - u1-walking-skeleton

Inputs: `inception/refined-mockups/mockups.md` (S0), `inception/refined-mockups/interaction-spec.md`, `inception/refined-mockups/design-system-mapping.md`, `inception/refined-mockups/accessibility-checklist.md`, `functional-spec.md`, `rules.md`.

## Hierarchy

```
AppShell
  SkipLink
  AppHeader            (brand; booking entries hidden until phase 3, BR3.7)
  main#main-content
    RouterOutlet
      SkeletonCheckPage   (route "/", replaced by the search page in phase 1)
        SearchButton
        StatusRegion
        StubOfferList
          StubOfferItem
  AppFooter            (fixed demo text, BR3.6)
ApiClient              (service: correlation ID and trace context on every call, BR2.1)
TelemetryService       (service: starts spans, exports to the Collector, never throws, BR2.6)
```

## Components

| Component | Inputs | Local state | Outputs and behavior |
| --- | --- | --- | --- |
| AppShell | none | theme (light or dark, follows the system setting) | Lays out header, main and footer |
| SkipLink | none | none | First focusable element; moves focus to `main` |
| AppHeader | none | none | Shows "SkyRoute"; no booking or sign-in entries in phases 0 to 2 |
| AppFooter | none | none | "Demo project. Test data only. No real tickets or payments." |
| SkeletonCheckPage | none | `state`: Idle, Searching, Results, Failed; `offers`; `correlationId` | Owns the S0 state machine in `functional-spec.md` |
| SearchButton | `disabled` | none | Emits a press; disabled while Searching (BR3.1) |
| StatusRegion | `state`, `count`, `correlationId` | none | Polite live region for progress and results; assertive for the error (BR3.2, BR3.4) |
| StubOfferList | `offers` | none | One StubOfferItem per offer |
| StubOfferItem | `offer` | none | "STUB", route, price formatted from the decimal string with its currency |

## Services

- **ApiClient**: every call gets a new correlation ID (UUID) and the current trace context; reads `X-Correlation-Id` from the response and hands it to the caller; maps a Problem answer to an error carrying the correlation ID; a network failure maps to the same error with the ID it sent.
- **TelemetryService**: one span per API call named after the route; attribute `correlation.id`; exports in batches to the Collector URL from configuration; export errors are swallowed and counted only in the browser console at debug level (BR2.6).

## Interaction flow

1. Press Search flights: `state` becomes Searching; StatusRegion announces "Searching".
2. Answer 200: `state` Results; StatusRegion reads "<n> stub offers received. Correlation ID: <id>".
3. Answer 503 or network error: `state` Failed; StatusRegion reads "The search service did not answer. Correlation ID: <id>."
4. A new press from Results or Failed clears the previous result first.

## Accessibility

- Skip link first; visible focus on every control; button reachable by keyboard.
- Status changes are announced; errors are not shown by color alone (text and an icon with a text label).
- Contrast and zoom follow `inception/refined-mockups/accessibility-checklist.md`; axe runs in the frontend workflow.

## API integration

| Call | Contract | Used by |
| --- | --- | --- |
| `POST /api/v1/searches` with the fixed body | C1 | SkeletonCheckPage through ApiClient |
| Span export (OTLP over HTTP) | Collector endpoint, frontend origin only | TelemetryService |

No form validation in the skeleton: the request is fixed (BR3.1).

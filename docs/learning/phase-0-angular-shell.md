# Phase 0 - Angular standalone shell with Material 3

## What it is

Modern Angular builds applications from *standalone components* (no NgModules) and keeps local state in *signals*, values that notify the template when they change. Angular Material 3 is the component library and theme system based on Material Design 3.

## Why SkyRoute uses it

The team Code Style practice mandates standalone components and signals. Phase 0 needs only the shell (header, main, footer) and the S0 skeleton check page, but every later screen is built inside this shell, so its accessibility (skip link, focus, live regions) and theming (light and dark following the system) are settled now.

## How it is implemented here

- `AppShell` lays out `SkipLink`, `AppHeader`, `main#main-content` with the router outlet, and `AppFooter` with the fixed text "Demo project. Test data only. No real tickets or payments." (BR3.6). The header shows only the brand until phase 3 (BR3.7).
- The theme is a Material 3 theme using `color-scheme: light dark`, so it follows the system setting; `AppShell` also exposes the current scheme as a signal read from `prefers-color-scheme`.
- `SkeletonCheckPage` owns the S0 state machine (Idle, Searching, Results, Failed) in signals; `SearchButton`, `StatusRegion`, `StubOfferList` and `StubOfferItem` are small presentational components.
- `ApiClient` adds a new lowercase UUID v4 in `X-Correlation-Id` to every call, reads the echoed ID, maps every non-200 answer and network error to one error type carrying the ID, and gives up at 10 s.
- The gateway and Collector URLs come from `config.json`, loaded at start-up; the container writes that file from environment variables.

## How it is tested

Vitest with Angular Testing Library and jsdom: footer text, header entries, skip link focus order, theme, the S0 transitions and texts, `ApiClient` correlation and error mapping, and `TelemetryService` propagation and export failure. axe checks the built S0 page in `ci-frontend.yml`.

## Spike

The spike checks, on a throwaway `spike/phase-0-angular-shell` branch that is never merged:

1. `ng new` with the current Angular CLI gives a standalone, strict, zoneless project whose unit tests run on Vitest.
2. `ng add @angular/material` produces a Material 3 theme that follows `prefers-color-scheme`.
3. The OpenTelemetry web SDK fetch instrumentation sees requests made by Angular's `HttpClient` with `withFetch()`.

Outcome: pending the owner's run. Points 1 and 2 were exercised while the frontend was generated; point 3 needs the running stack and is checked by hand at the skeleton checkpoint. The owner records the outcome here.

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

### Outcome (run 2026-12-21)

1. Holds, with one open point. Angular CLI 22.3.2 project: standalone components, no `zone.js` dependency and no `provideZoneChangeDetection` (zoneless), unit tests through `@angular/build:unit-test` with Vitest. TypeScript is 6.0.3, where `strict` is on by default even though `tsconfig.json` does not set it: a probe file compiled with the frontend's settings failed with TS7006 (implicit `any`) and TS2322 (`null` to `string`). Open: `strictTemplates` is not set in `angularCompilerOptions`; whether Angular 22 enables it by default was not checked, so it is set explicitly or checked in phase 1.
2. Holds. `styles.scss` applies `mat.theme()` and `color-scheme: light dark`, so the Material 3 theme follows `prefers-color-scheme`.
3. Holds. A search made from the skeleton page with `HttpClient` and `withFetch()` produced a root span from `@opentelemetry/instrumentation-fetch` in service `frontend`, in the same trace as the gateway, `search-service` and `provider-ignav` spans, so the fetch instrumentation sees the request and propagates `traceparent`.

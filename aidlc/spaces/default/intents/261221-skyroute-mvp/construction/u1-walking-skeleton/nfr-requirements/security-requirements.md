# Security Requirements - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/functional-design/functional-spec.md` and `rules.md` (BR2.2, BR3.5, BR4.2, BR4.4), `inception/requirements-analysis/requirements.md` (NFR9, NFR10, NFR15), `inception/contract-design/contract-summary.md` (C8), project Forbidden and Mandated rules, `nfr-requirements-questions.md`.

## Scope

The skeleton has no authentication: it carries no personal data, no bookings and no payments. Keycloak runs in the core stack but no route requires a token until phase 3. The threats in scope are leaked secrets, vulnerable dependencies and images, cross-origin misuse of the gateway and the Collector, and untrusted header values reaching logs.

## Requirements

| ID | Requirement | Verification |
| --- | --- | --- |
| NFR9.1 | No secret, token, key or `.env` file is committed; configuration that differs per machine comes from environment variables with documented names | Secret scan on every pull request (BR4.2) |
| NFR9.2 | A secret found by the scan fails the check and blocks the merge | CI required check |
| NFR9.3 | The WireMock Ignav stand-in needs no key; `provider-ignav` reads its key name from configuration and starts without a real key in phase 0 | Service start test with no key set |
| NFR10.1 | No critical finding in dependency checks or image scans of the gateway, search stub, adapter and frontend images | Dependency and image scans in CI (BR4.4) |
| NFR10.2 | Base images are pinned by version, never `latest` | Review of the Compose file and Dockerfiles |
| NFR15.1 | No personal data in logs, traces or span attributes; the skeleton handles none, and span attributes are limited to route, status, provider and `correlation.id` | Log and trace inspection in the end-to-end test |
| NFR11.1 | The gateway keeps an incoming `X-Correlation-Id` only when it is a well-formed UUID (36 characters, hexadecimal groups 8-4-4-4-12, either case, normalized to lowercase); any other value is replaced and never written to logs or spans | Gateway tests with missing, malformed, oversized and control-character values (BR2.2) |
| NFR11.2 | An invalid `traceparent` starts a new trace and is never echoed | Gateway test |

## Cross-origin rules (gateway and OpenTelemetry Collector)

| ID | Requirement |
| --- | --- |
| NFR9.4 | Only the configured frontend origin is allowed; no wildcard origin; credentials not allowed (no cookies in phase 0) |
| NFR9.5 | Allowed methods: `GET`, `POST`, `OPTIONS` on the gateway; `POST`, `OPTIONS` on the Collector's span endpoint |
| NFR9.6 | Allowed request headers: `Content-Type`, `X-Correlation-Id`, `traceparent`, `tracestate` |
| NFR9.7 | Exposed response header: `X-Correlation-Id`, so S0 can read and show it |
| NFR9.8 | A preflight from any other origin gets no allow headers; the frontend origin is set per profile (`local` default `http://localhost:4200`) |

## Network exposure

- Only the gateway, the frontend, Jaeger's UI and the Collector's span endpoint are published to the host; the search stub, adapter and WireMock stand-in are reachable only on the Compose network.
- Internal `/internal/v1/**` routes are never routed by the gateway (C2).

## Threats considered

| Threat | Control |
| --- | --- |
| Secret pushed to the repository | NFR9.1, NFR9.2 |
| Header injection into logs through `X-Correlation-Id` | NFR11.1 |
| Another site using the gateway or flooding the Collector from a browser | NFR9.4 to NFR9.8 |
| Known-vulnerable libraries or images | NFR10.1, NFR10.2 |
| Direct calls to internal services from the host | Network exposure rules above |

# Reliability Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/reliability-requirements.md` (NFR11.3, NFR12.1, NFR12.2, NFR13.3 to NFR13.8, NFR14.1), `observability-requirements.md`, `tech-stack-decisions.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md` (WF3, S0 states), `inception/contract-design/contract-summary.md` (C1, C2), `nfr-design-questions.md` Q1.

## Failure handling per hop (Q1)

| Failure | Detected by | Answer | S0 shows |
| --- | --- | --- | --- |
| Adapter down, error, or slower than 3 s | Search stub client timeout or error | `503 /problems/no-provider-available` with correlation ID | Error text and the correlation ID; search can be retried |
| Search stub down or slower than 4 s | Gateway route timeout or connection error | `503` Problem with correlation ID from the gateway | Same error text |
| Gateway unreachable or no answer in 10 s | Browser fetch abort | No server answer | Same error text with the ID the browser generated |
| Any other non-200 (400, 404, 5xx) | Frontend API client | Problem Details passed through | Same error text; never a blank page |
| 200 with no offers | Frontend | Valid C1 result | "No offers found" message |

Phase 0 uses timeouts only: no retry and no circuit breaker. The per-provider breaker and retries arrive in phase 2 (docs/07 F2-3). Each failure is answered once, so there is no retry storm by construction.

## Health checks (NFR13.3, NFR13.4)

- Java services: Spring Boot health endpoint (`UP` or `DOWN`), used by the Compose health check every 5 s, start period 60 s.
- Infrastructure containers: their own readiness command (database ready, Redis ping, Keycloak and LocalStack health URLs).
- Compose `depends_on` with `condition: service_healthy`: the gateway waits for the stub, the stub for the adapter, the adapter for WireMock.
- `scripts/verify.sh` waits for every health check up to the NFR13.1 and NFR13.2 limits and names any container still unhealthy; it does not stop the healthy ones.

## Configuration failures (NFR13.8)

Each service binds its configuration to typed, validated properties at start; a missing or invalid value stops the service with a message naming the property.

## Telemetry failures (NFR11.3)

Span and metric export is asynchronous and batched. When the Collector or Jaeger is down, the exporter drops the batch after one attempt with a 2 s timeout (Java services) and the browser SDK uses a bounded queue of 512 spans that drops the oldest; neither ever blocks or fails a request. Verified by running the end-to-end search with the observability profile off.

## Quality gates (NFR12.1, NFR12.2, NFR14.1)

- JaCoCo enforces 70% overall per service; the 80% domain floor applies to the `domain` package once it holds a class. Stub services keep their logic in `application` and `adapters`, so the overall floor governs them in phase 0.
- SonarCloud runs when its project exists; until then, the pull request records that it was not run. This is a known gap tracked in the external dependency map, not a waiver of NFR12: the first pull request after the project exists must pass it.
- axe runs in the frontend workflow; component tests cover keyboard focus order and the skip link.

## Recovery

Containers restart with `restart: unless-stopped`; no state needs restoring. Rollback is reverting the squash commit on `main` and restarting the stack.

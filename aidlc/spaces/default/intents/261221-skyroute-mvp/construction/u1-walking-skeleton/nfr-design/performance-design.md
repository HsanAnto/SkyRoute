# Performance Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/performance-requirements.md` (NFR13.1, NFR13.2, NFR16.1, NFR16.2), `scalability-requirements.md`, `tech-stack-decisions.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C2), `nfr-design-questions.md`.

## Latency budget for one stub search

| Hop | Budget | Design |
| --- | --- | --- |
| Browser to gateway | 10 s give-up (NFR13.7) | The frontend cancels the request at 10 s and moves S0 to Failed |
| Gateway to search stub | 4 s response timeout (NFR13.6) | Route-level response timeout; on timeout the gateway answers a Problem with the correlation ID |
| Search stub to adapter | 3 s timeout (NFR16.2, C2) | Connect timeout 1 s, read timeout 3 s on the HTTP client; no retry, no breaker in phase 0 (Q1) |
| Adapter to WireMock stand-in | 2 s timeout | Keeps the adapter's own answer inside the 3 s budget |
| Normal path | p95 under 1 s (NFR16.1) | WireMock answers with no artificial delay; the stub maps two offers with no I/O beyond the one call |

The nested timeouts shrink at each hop (10 s, 4 s, 3 s, 2 s), so an inner timeout always fires and is reported before the outer one.

## Start-up time

- NFR13.1 (core within 180 s) and NFR13.2 (apps within 5 minutes): timings are taken by `scripts/verify.sh` from the start command until every health check passes, with images already built and pulled; image build time is excluded and reported separately.
- Java services use the default Spring Boot start with lazy initialization off; heap fixed at 384 MB maximum so start-up does not trigger repeated heap growth.
- Compose health checks poll every 5 s with a start period of 60 s for Java services and 120 s for Keycloak and LocalStack.

## Resource pooling

- One HTTP connection pool per outbound client (gateway to stub, stub to adapter, adapter to WireMock), small (10 connections) because one user drives the skeleton.
- No database or cache pools are used by skeleton services.

## Measuring NFR16.1

`scripts/measure-search.sh` (local only, not in CI) sends 100 sequential `POST /api/v1/searches` after one warm-up call and prints p50 and p95 from the response times. The target is informative; the enforced limit is the 3 s adapter budget, tested with a WireMock fixed delay.

## Caching

None in phase 0; the search cache arrives with search-service in phase 1.

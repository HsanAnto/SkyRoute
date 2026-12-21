# NFR Design - u1-walking-skeleton - Questions

Inputs read: `construction/u1-walking-skeleton/nfr-requirements/` (performance, security, scalability, reliability, observability, tech stack), `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2, C8), `inception/domain-design/components.md`.

Already settled and not asked again: 3 s adapter budget, 4 s gateway wait, 10 s browser give-up, 100% sampling with Jaeger in memory capped at 10,000 traces, CORS allow-list and exposed header, published ports, JSON logs with correlation and trace IDs, stateless services.

The NFR Requirements review (READY) raised two points that need your decision here: the 16 GB budget has no pass/fail check (Q2), and lowercase normalization of the correlation ID conflicts with "kept as sent" in BR2.2 (Q3).

## Q1. [Architect] Resilience between the search stub and the adapter in phase 0

A. Timeout only (3 s), no retry and no circuit breaker; the per-provider circuit breaker and retry policy arrive with search-service in phase 1, where they have real providers to protect
B. Timeout plus a Resilience4j circuit breaker now, so the skeleton already proves the pattern end to end
C. Timeout plus one retry with no breaker
X. Other (please specify)

[Answer]: A. Timeout only in phase 0. Note that per docs/07 (F2-3), the per-provider circuit breaker and retries arrive in phase 2, not phase 1.

## Q2. [Architect] How the 16 GB budget is enforced

A. A memory limit on every container in the Compose file (Java services 512 MB container with 384 MB heap, Jaeger 512 MB, the rest sized per container), the sum of all limits kept under 8 GB, and `scripts/verify.sh` failing when the sum exceeds it
B. Limits only on the Java services and Jaeger; the 16 GB claim checked by hand once at the skeleton checkpoint
C. No limits in phase 0; measure with `docker stats` at the checkpoint and set limits in phase 3
X. Other (please specify)

[Answer]: A. A memory limit on every container in the Compose file (Java services 512 MB container with 384 MB heap, Jaeger 512 MB, the rest sized per container), the sum of all limits kept under 8 GB, and `scripts/verify.sh` failing when the sum exceeds it

## Q3. [Architect] Case of a kept correlation ID

A. Kept exactly as sent (BR2.2 wins); validation accepts either case; the frontend always sends lowercase, so the normal path is lowercase anyway; NFR11.1's "normalized to lowercase" is corrected
B. Normalized to lowercase at the gateway; BR2.2 is read as "kept as the same UUID value", and the echoed header is the lowercase form
X. Other (please specify)

[Answer]: B. Normalized to lowercase at the gateway; BR2.2 is read as "kept as the same UUID value", and the echoed header is the lowercase form

## Ambiguity check

- Q1: the phase was wrong in the question; checked against `docs/07-backlog.md` line 48 (F2-3: fan-out with timeouts, retry and a circuit breaker per provider). Phase 1 (U2) keeps a timeout only too; the breaker and retries belong to the phase 2 Unit.
- Q2: "the rest sized per container" made concrete below so the 8 GB sum is checkable: PostgreSQL 512 MB, Redis 128 MB, Keycloak 768 MB, LocalStack 768 MB, Mailpit 64 MB, WireMock 256 MB, frontend (static server) 64 MB, Collector 256 MB, Prometheus 384 MB, Grafana 256 MB, Jaeger 512 MB, three Java services 512 MB each. Sum about 5.5 GB with every profile on, under the 8 GB ceiling. Shown in the summary for confirmation.
- Q3: BR2.2 in the completed Functional Design says "kept as sent"; this answer reads it as "the same UUID value". Recorded as the authoritative reading for U1 and added to the end-of-Inception documentation update; no contradiction is left open.

## Consolidated Summary Confirmation

- Resilience: search stub to adapter uses a 3 s timeout only, no retry and no breaker; gateway waits 4 s for the stub; browser gives up at 10 s; per-provider breaker and retries arrive in phase 2 (F2-3) (Q1).
- Memory: every container has a memory limit (PostgreSQL 512 MB, Redis 128 MB, Keycloak 768 MB, LocalStack 768 MB, Mailpit 64 MB, WireMock 256 MB, frontend 64 MB, Collector 256 MB, Prometheus 384 MB, Grafana 256 MB, Jaeger 512 MB, Java services 512 MB with 384 MB heap); the sum stays under 8 GB and `scripts/verify.sh` fails when it does not (Q2).
- Correlation ID: the gateway lowercases a valid UUID (any case accepted), replaces anything else, and echoes the lowercase value; logs, spans and the page all show the lowercase form (Q3).
- Security: CORS allow-list for the frontend origin on gateway and Collector, with the allowed and exposed headers from NFR9.4 to NFR9.8; Collector span endpoint limited to 1 MB per request; all published ports bound to 127.0.0.1; internal services not published.
- Observability: OpenTelemetry in each Java service and the browser, everything sent to the Collector, which forwards to Jaeger; Prometheus scrapes each service; one Grafana dashboard.
- Logical components: frontend, gateway, search stub, adapter, WireMock stand-in, Collector, Jaeger, Prometheus, Grafana, plus the unused core containers; failure domains and blast radius per component.

Does this all look correct before I generate the artifact?

- Looks correct
- Request changes

[Answer]: Looks correct

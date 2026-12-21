# Observability Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/observability-requirements.md` (NFR11.4 to NFR11.10, NFR15.2), `security-requirements.md`, `tech-stack-decisions.md`, `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C8).

## Tracing architecture

```mermaid
sequenceDiagram
  participant B as Browser (OTel web SDK)
  participant G as Gateway
  participant S as Search stub
  participant A as provider-ignav
  participant C as OTel Collector
  participant J as Jaeger
  B->>G: POST /api/v1/searches (traceparent, X-Correlation-Id)
  G->>S: forward (traceparent, X-Correlation-Id lowercase)
  S->>A: POST /internal/v1/search (same headers)
  A-->>S: offers
  S-->>G: C1 result
  G-->>B: 200 + X-Correlation-Id
  B--)C: browser spans
  G--)C: spans
  S--)C: spans
  A--)C: spans
  C--)J: all spans
```

Text fallback: the browser starts the trace and sends `traceparent` with the correlation ID; each service continues the same trace and sends its spans to the Collector, which forwards them to Jaeger, so one trace covers browser, gateway, stub and adapter.

| ID | Design |
| --- | --- |
| NFR11.4 | Sampler set to always-on in every service and the browser for the `local` profile |
| NFR11.5 | W3C trace context propagation; each service adds `correlation.id` as a span attribute from the header; error spans set status error with the Problem type |
| NFR11.6 | Jaeger all-in-one with in-memory storage, max traces 10,000, container limit 512 MB |
| NFR11.7 | Collector and Jaeger belong to the `observability` profile; with the profile off, exporters drop spans silently (reliability design) |

## Logging

| ID | Design |
| --- | --- |
| NFR11.8 | Spring Boot structured JSON logging (ECS format) to stdout; `correlationId` and `traceId` placed in the logging context by a request filter in each service and cleared after the request |
| NFR15.2 | No request or response body logging; header logging off except the correlation ID; the rejected correlation value is never logged |

## Metrics and health

| ID | Design |
| --- | --- |
| NFR11.9 | Health and Prometheus endpoints exposed on each service's management port, reachable only on the Compose network; Prometheus scrapes every 15 s |
| NFR11.10 | Micrometer HTTP server metrics (count, errors, duration histogram) per route; gateway metrics per route id |

## Dashboard

One provisioned Grafana dashboard, "Walking skeleton": request rate, error rate and p95 duration per service, plus the gateway per downstream route. Provisioned from files in `infra/docker-compose/grafana/` so it exists after every start.

## SLIs

Computed on the dashboard from the duration histogram: share of searches under 1 s and share answered 200. No alerting in this intent.

## Correlation ID propagation

Set or normalized at the gateway (security design), forwarded on every HTTP call as `X-Correlation-Id`, recorded in logs and spans, echoed to the browser and shown on S0. Events carry it from phase 3.

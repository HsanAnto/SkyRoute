# Observability Requirements - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/functional-design/functional-spec.md` and `rules.md` (BR1.2, BR1.6, BR2.1 to BR2.6), `inception/requirements-analysis/requirements.md` (NFR11, NFR15), `inception/contract-design/contract-summary.md` (C8), `nfr-requirements-questions.md` Q2.

## Tracing

| ID | Requirement |
| --- | --- |
| NFR11.4 | 100% of traces are sampled locally (Q2) |
| NFR11.5 | One trace spans the browser call, the gateway, the search stub and the adapter; every span carries `correlation.id`; the failed hop is marked as an error (BR2.5, BR3.4) |
| NFR11.6 | Jaeger stores traces in memory only, at most 10,000 traces, oldest dropped first; the Jaeger container is limited to 512 MB (Q2) |
| NFR11.7 | Jaeger and the OpenTelemetry Collector run only with the observability profile (BR1.2); the browser exports spans to the Collector, the services export to the Collector too, and the Collector forwards to Jaeger |

## Logging

| ID | Requirement |
| --- | --- |
| NFR11.8 | Every log line is one JSON object with at least timestamp, level, service, message, `correlationId` and `traceId` when inside a request (BR1.6, BR2.4) |
| NFR15.2 | Logs contain no request bodies, no personal data and no header values other than the kept correlation ID |

## Metrics and health

| ID | Requirement |
| --- | --- |
| NFR11.9 | Every backend service exposes a health endpoint answering `UP` or `DOWN` and a metrics endpoint scraped by Prometheus when the observability profile is on |
| NFR11.10 | Each service reports at least request count, error count and request duration per route; the gateway also reports them per downstream route |

## Dashboards and alerts

- One Grafana dashboard for the skeleton: requests, errors and p95 duration per service.
- No alerting in this intent: the stack runs on demand on a laptop (team Deployment practices).

## SLIs

| SLI | Definition | Objective in phase 0 |
| --- | --- | --- |
| Stub search latency | Share of `POST /api/v1/searches` answered under 1 s | Informative only (performance NFR16.1) |
| Stub search success | Share answered 200 while the adapter runs | 100% in the end-to-end test |

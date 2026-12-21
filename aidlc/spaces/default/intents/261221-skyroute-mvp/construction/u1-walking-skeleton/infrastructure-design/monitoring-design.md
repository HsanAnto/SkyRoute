# Monitoring Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-design/observability-design.md`, `reliability-design.md`, `performance-design.md`, `logical-components.md`, `infrastructure-specification.md`.

## Metrics & KPIs

| Metric | Source | Threshold | Why it matters |
| --- | --- | --- | --- |
| `http_server_requests_seconds` count by service, route, status | Micrometer, scraped by Prometheus | Informative | Request rate per service (NFR11.10) |
| Same, status 4xx and 5xx | Micrometer | Any 5xx in the happy-path step of `verify.sh` fails it; the expected 503 of its failure-path step does not | Error rate per service |
| p95 of `http_server_requests_seconds` for `POST /api/v1/searches` at the gateway | Micrometer histogram | Under 1 s, informative (NFR16.1) | Skeleton latency |
| Gateway per downstream route (`spring_cloud_gateway_requests_seconds`) | Micrometer | Informative | Shows which hop is slow |
| `up` per scrape target | Prometheus | 1 for gateway, stub and adapter | Health of the scrape path |
| Container memory use against limit | `docker stats` in `verify.sh` | Under each limit; sum of limits under 8,192 MB | NFR16.4 |

## Alerts

| Alert | Condition | Severity | Routes to |
| --- | --- | --- | --- |
| None in this intent | - | - | The stack runs on demand on a laptop; failures surface in `verify.sh`, CI and S0 (team Deployment practice) |

## SLIs / SLOs

| SLI | SLO target | Measurement window |
| --- | --- | --- |
| Share of stub searches answered under 1 s | Informative only in phase 0 | 100 calls from `scripts/measure-search.sh` |
| Share of stub searches answered 200 while the adapter runs | 100% | The `verify.sh` run |
| Trace completeness: a search's trace in Jaeger has spans from browser, gateway, stub and adapter | 100% | The `verify.sh` run (lookup by `correlation.id` tag) |

## Logs & Tracing

- Logs: every Java service writes ECS JSON to stdout; read with `docker compose logs <service>`. No log aggregation service in this intent; searching by `correlationId` is done with the Jaeger tag or `docker compose logs | grep`.
- Tracing: services export OTLP to `otel-collector:4318`; the browser exports to `http://127.0.0.1:4318` (CORS for the frontend origin); the Collector batches (1 s or 512 spans) and forwards to Jaeger over OTLP. `verify.sh` polls Jaeger for the trace every 2 s for at most 30 s. Sampler always-on. Jaeger memory storage, 10,000 traces.
- Browser propagation: the OpenTelemetry fetch instrumentation adds `traceparent` only to requests whose URL matches the gateway origin (propagation allow-list), never to third-party URLs. The correlation ID is a separate header the frontend generates as a lowercase UUID v4.

## Dashboard: "Walking skeleton"

| Panel | Query basis |
| --- | --- |
| Requests per second by service | rate of request count |
| Error rate by service | rate of 5xx over all |
| p95 latency by service | histogram quantile 0.95 |
| Gateway downstream p95 by route | gateway route histogram |
| Scrape targets up | `up` |

Provisioned from `infra/docker-compose/grafana/provisioning/` so it exists on every start.

# Logical Components - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/` (all six files), `construction/u1-walking-skeleton/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md`, and the designs in this folder.

## Inventory

| Component | Kind | Role in the skeleton | Failure domain | Blast radius if it fails | Isolation |
| --- | --- | --- | --- | --- | --- |
| Frontend (S0) | UI, static | Starts the search, shows results or error, starts the trace | Browser | Nothing to use; backend unaffected | Served alone; 10 s give-up |
| api-gateway | Service | Single entry, CORS, correlation ID, routing | Apps | Every search fails; page shows error | 4 s route timeout; no route to internal paths |
| search-service stub | Service | Maps the fixed search to one adapter call and C1 shape | Apps | Searches fail with 503 | 3 s adapter timeout |
| provider-ignav | Service | Calls the Ignav stand-in and maps to C2 | Apps | Searches fail with 503 no-provider-available | 2 s WireMock timeout |
| WireMock Ignav stand-in | Test double | Recorded Ignav answers, no key | Apps | Same as adapter down | Network-only, no host port |
| OTel Collector | Observability | Receives browser and service spans, forwards to Jaeger | Observability | No traces; requests unaffected | Async export, 1 MB body cap |
| Jaeger | Observability | Stores and shows traces in memory | Observability | No traces; requests unaffected | 10,000 traces, 512 MB |
| Prometheus | Observability | Scrapes metrics | Observability | No metrics; requests unaffected | Pull model |
| Grafana | Observability | Dashboard | Observability | No dashboard | Read-only to Prometheus |
| PostgreSQL, Redis, Keycloak, LocalStack, Mailpit | Core infrastructure | Started and healthy (AC1.1.1); unused by skeleton services | Core | Start check fails; searches unaffected | Not on the search path |

## Failure domains

- **Apps**: the search path (gateway, stub, adapter, WireMock). Any failure here is visible on S0 as an error with the correlation ID.
- **Observability**: Collector, Jaeger, Prometheus, Grafana. Failures never reach the search path.
- **Core**: infrastructure for later phases. Failures only fail the start check.

## Shared resources

- The Compose network (single bridge network).
- The host's memory, bounded by per-container limits summing to 5,504 MB (scalability design).
- No shared database, cache or queue between skeleton services.

## Where NFR patterns apply

| Pattern | Components |
| --- | --- |
| Nested timeouts | Frontend, gateway, stub, adapter |
| CORS allow-list | Gateway, Collector |
| Correlation ID normalization | Gateway |
| Health checks and start order | Every container |
| Memory limits | Every container |
| Structured logs, traces, metrics | Gateway, stub, adapter; browser for traces |

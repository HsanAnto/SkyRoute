# Scalability Design - u1-walking-skeleton

Inputs: `construction/u1-walking-skeleton/nfr-requirements/scalability-requirements.md` (NFR16.3, NFR16.4, NFR16.5, NFR17.1), `performance-requirements.md`, `tech-stack-decisions.md`, `nfr-design-questions.md` Q2.

## Approach

One instance of each container on one laptop (NFR16.3). Services are stateless (NFR16.5): no session, no in-memory data between requests, the correlation ID travels in headers. Later phases can therefore run more instances behind the gateway without a design change.

## Memory budget (NFR16.4, Q2)

Every container in `infra/docker-compose/` has a memory limit:

| Container | Profile | Limit |
| --- | --- | --- |
| PostgreSQL | core | 512 MB |
| Redis | core | 128 MB |
| Keycloak | core | 768 MB |
| LocalStack | core | 768 MB |
| Mailpit | core | 64 MB |
| WireMock Ignav stand-in | apps | 256 MB |
| api-gateway | apps | 512 MB (heap 384 MB) |
| search-service stub | apps | 512 MB (heap 384 MB) |
| provider-ignav | apps | 512 MB (heap 384 MB) |
| frontend (static server) | apps | 64 MB |
| OpenTelemetry Collector | observability | 256 MB |
| Jaeger | observability | 512 MB |
| Prometheus | observability | 384 MB |
| Grafana | observability | 256 MB |
| Total with every profile | | 5,504 MB |

Rule: the sum of all limits must stay under 8,192 MB, leaving at least half of a 16 GB machine for the operating system, the IDE and the browser. `scripts/verify.sh` reads the effective Compose configuration, sums the limits of every service, and fails when a service has no limit or the sum exceeds 8,192 MB. A container that exceeds its limit is restarted by Docker and its health check fails, which the start output names (NFR13.4).

Java services set the maximum heap explicitly (384 MB), so the 128 MB gap to the container limit covers metaspace, threads and buffers.

## Zero spend (NFR17.1)

Every component is a local container or a free tool; no cloud account, paid plan or hosted service is called. The WireMock stand-in replaces the Ignav API.

## Not designed in phase 0

Load balancing, partitioning, auto-scaling and queues: not needed for one local user. The first load test is the phase 2 search test.

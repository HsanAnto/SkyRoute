# Local stack (Docker Compose)

Everything SkyRoute needs locally runs from this folder. One network (`skyroute`), every image pinned, every
container with a memory limit, every published port bound to 127.0.0.1. No cloud resource is used.

## Profiles

| Command (from this folder) | Starts |
| --- | --- |
| `docker compose up -d` | `core`: PostgreSQL, Redis, Keycloak (dev mode, empty `skyroute` realm), Mailpit |
| `docker compose --profile apps up -d` | core plus the WireMock Ignav stand-in, `provider-ignav`, `search-service`, `api-gateway`, `frontend` |
| `docker compose --profile apps --profile observability up -d` | everything, plus the OpenTelemetry Collector, Jaeger, Prometheus and Grafana |
| `docker compose --profile apps --profile observability down` | stops and removes the containers (add `-v` to drop the PostgreSQL volume) |

The first `--profile apps` start builds the four images; rebuild after a code change with
`docker compose --profile apps build`.

## Addresses

| URL | What |
| --- | --- |
| http://localhost:4200 | Frontend (skeleton check page) |
| http://localhost:8080 | api-gateway (`POST /api/v1/searches`); port from `GATEWAY_PORT` |
| http://localhost:4318 | Collector OTLP HTTP receiver (browser spans) |
| http://localhost:16686 | Jaeger UI (search by tag `correlation.id=<id>`) |
| http://localhost:9090 | Prometheus |
| http://localhost:3000 | Grafana, dashboard "Walking skeleton" (user `admin`) |
| http://localhost:8180 | Keycloak admin console (user `admin`) |
| http://localhost:8025 | Mailpit |

PostgreSQL is published on `127.0.0.1:5432` for local tools (psql, an IDE). The gateway and PostgreSQL host ports
are configurable, see below; every other address is fixed.

Not published: `search-service` (8081), `provider-ignav` (8091), the WireMock stand-in, Redis and the Collector's
health port. Internal endpoints (`/internal/v1/**`) are reachable only on the
Compose network.

## Configure

Copy `.env.example` to `.env` to change a value; never commit `.env`. Without `.env` the same local defaults
apply. Variables: `GATEWAY_PORT`, `POSTGRES_PORT`, `FRONTEND_ORIGIN`, `API_BASE_URL`, `OTLP_TRACES_URL`,
`POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`.

### Host ports

| Variable | Default | What it sets |
| --- | --- | --- |
| `GATEWAY_PORT` | 8080 | The host port of `api-gateway` (`127.0.0.1:<port>`). The frontend's API address defaults to `http://localhost:<port>`, and `scripts/verify.sh` and `scripts/measure-search.sh` read the port Compose published. |
| `POSTGRES_PORT` | 5432 | The host port of PostgreSQL (`127.0.0.1:<port>`), for local tools only. |

Change one when another program on your machine already listens on that port (for example a local PostgreSQL, or
the Apache server an EDB PostgreSQL install adds on 8080). Inside the Compose network nothing changes: services
keep using `api-gateway:8080` and `postgres:5432`. If you set `API_BASE_URL` yourself it wins over `GATEWAY_PORT`.
The gateway allows the frontend's origin (`FRONTEND_ORIGIN`), so changing the gateway port needs no CORS change.

LocalStack (SNS, SQS) is not in the phase 0 stack: current releases need a LocalStack account auth token and
nothing uses SNS or SQS before phase 3. It is added back in phase 3, with `LOCALSTACK_AUTH_TOKEN` from a free
LocalStack account read from your shell environment (never a file) and from a repository secret in CI.

## Memory

| Container | Limit |
| --- | --- |
| PostgreSQL | 512 MB |
| Redis | 128 MB |
| Keycloak | 768 MB |
| Mailpit | 64 MB |
| WireMock Ignav stand-in | 256 MB |
| api-gateway, search-service, provider-ignav | 512 MB each (heap 384 MB) |
| frontend | 64 MB |
| Collector | 256 MB |
| Jaeger | 512 MB |
| Prometheus | 384 MB |
| Grafana | 256 MB |
| Total | 4,736 MB |

`scripts/verify.sh` fails when a container has no limit or the sum reaches 8,192 MB.

## Timeouts (total time, connect included)

provider-ignav to the stand-in 2 s, search-service to provider-ignav 3 s, gateway to search-service 4 s, browser
to gateway 10 s: each inner limit fires first.

## Verify

From the repository root:

```bash
bash scripts/verify.sh          # starts the stack, checks health, a search, its trace in Jaeger and the failure path
bash scripts/measure-search.sh  # 100 searches, prints p50 and p95 (local only)
```

## Health

Each service has a Docker health check and starts only when the service it calls is healthy
(stand-in, then `provider-ignav`, then `search-service`, then `api-gateway`, then `frontend`). The Collector image
has no shell, so it has no Docker health check; `verify.sh` checks its health extension instead. A container
that is not healthy is named by `docker compose ps`.

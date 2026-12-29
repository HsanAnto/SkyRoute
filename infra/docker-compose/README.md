# Local stack (Docker Compose)

Everything SkyRoute needs locally runs from this folder. One network (`skyroute`), every image pinned, every
container with a memory limit, every published port bound to 127.0.0.1. No cloud resource is used.

## Profiles

| Command (from this folder) | Starts |
| --- | --- |
| `docker compose up -d` | `core`: PostgreSQL, Redis, Keycloak (dev mode, empty `skyroute` realm), Mailpit |
| `docker compose --profile apps up -d` | core plus the three WireMock stand-ins, `provider-ignav`, `search-service`, `api-gateway`, `frontend` |
| `docker compose --profile apps --profile observability up -d` | everything, plus the OpenTelemetry Collector, Jaeger, Prometheus and Grafana |
| `docker compose --profile apps --profile observability down` | stops and removes the containers (`-v` also deletes the volumes, see "Data that survives") |

The profile `load` holds only k6 and is started by `scripts/load-test.sh`, never by `up` (see "Load test").

The first `--profile apps` start builds the four images; rebuild after a code change with
`docker compose --profile apps build`.

## Addresses

| URL | What |
| --- | --- |
| http://localhost:4200 | Frontend (search page); http://127.0.0.1:4200 redirects here, the only address the gateway accepts |
| http://localhost:8080 | api-gateway (`/api/v1/airports`, `/api/v1/searches`, `/api/v1/offers/{offerId}` and its `/booking-link`); port from `GATEWAY_PORT` |
| http://localhost:4318 | Collector OTLP HTTP receiver (browser spans) |
| http://localhost:16686 | Jaeger UI (search by tag `correlation.id=<id>`) |
| http://localhost:9090 | Prometheus |
| http://localhost:3000 | Grafana, dashboards "Search across providers", "Ignav response times" and "Walking skeleton" (user `admin`) |
| http://localhost:8180 | Keycloak admin console (user `admin`) |
| http://localhost:8025 | Mailpit |

PostgreSQL is published on `127.0.0.1:5432` for local tools (psql, an IDE). The gateway and PostgreSQL host ports
are configurable, see below; every other address is fixed.

Not published: `search-service` (8081), `provider-ignav` (8091), the three WireMock stand-ins, Redis and the Collector's
health port. Internal endpoints (`/internal/v1/**`) are reachable only on the
Compose network.

## Configure

Copy `.env.example` to `.env` to change a value; never commit `.env`. Without `.env` the same local defaults
apply. Variables: `GATEWAY_PORT`, `POSTGRES_PORT`, `FRONTEND_ORIGIN`, `API_BASE_URL`, `OTLP_TRACES_URL`,
`POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, `GRAFANA_ADMIN_PASSWORD`, and those of the sites and the time limits below.

`docker compose config` prints every value, passwords and the Ignav key included. Do not share or save its output.

### Ignav

| Variable | Default | What it sets |
| --- | --- | --- |
| `IGNAV_REAL_API` | `false` | Only the exact text `true` turns real calls on, which use the free allowance. Otherwise the WireMock stand-in answers |
| `IGNAV_API_KEY` | empty | The key, given only to `provider-ignav` and used only while real calls are on |
| `IGNAV_INCLUDE_AGENCIES` | `false` | Whether fares and booking links of travel agencies are used too |

How to turn real calls on and off, and what each action costs, is in `providers/provider-ignav/README.md`. After a change
create the container again with `docker compose --profile apps up -d provider-ignav`; `restart` keeps the old values. When
the adapter refuses its settings it keeps restarting, `search-service` waits for it, and
`docker compose --profile apps logs provider-ignav` names the setting.

### SerpApi and SkyRoute Air

Two WireMock stand-ins, `serpapi-wiremock` and `skyroute-air-wiremock`, answer in place of these sites until their services
exist. They have offers from Bogota to Barcelona and, for the load test, on every departure from Buenos Aires (`EZE`); for every
other route they answer without offers. Their files are in
`wiremock/serpapi/` and `wiremock/skyroute-air/`, and WireMock reads them at start: `docker compose restart` the container
after a change.

| Variable | Default | What it sets |
| --- | --- | --- |
| `PROVIDER_SERPAPI_ACTIVE` | `true` | Whether a search asks SerpApi. Set it to `false` before real Ignav calls |
| `PROVIDER_SKYROUTE_AIR_ACTIVE` | `true` | The same for SkyRoute Air |

After a change create `search-service` again with `docker compose --profile apps up -d search-service`.

To see a site fail, stop its container, or tell the stand-in of SkyRoute Air to fail and then to work again:

```bash
docker compose exec skyroute-air-wiremock curl -sS -X PUT -d '{"state":"failing"}' http://localhost:8080/__admin/scenarios/skyroute-air/state
docker compose exec skyroute-air-wiremock curl -sS -X PUT -d '{"state":"Started"}' http://localhost:8080/__admin/scenarios/skyroute-air/state
```

### Allowance of Ignav and SerpApi

| Variable | Default | What it sets |
| --- | --- | --- |
| `SERPAPI_MONTHLY_LIMIT` | 250 | SerpApi calls per UTC month; SerpApi is skipped at 90% of it |
| `SERPAPI_DAILY_CAP` | 30 | SerpApi calls per UTC day |
| `SERPAPI_FAILED_CALL_CAP` | 30 | Failed SerpApi calls per UTC day |
| `IGNAV_LIFETIME_TOTAL` | 1000 | Free Ignav calls in total; Ignav is skipped at 90% of it |
| `IGNAV_CALLS_ALREADY_USED` | 0 | Calls of that total that the lifetime counter does not hold |
| `IGNAV_DAILY_CAP` | 30 | Ignav calls per UTC day |
| `IGNAV_FAILED_CALL_CAP` | 30 | Failed Ignav calls per UTC day |

### Exchange rates

`../config/exchange-rates.yaml` holds the fixed rates and the date they were set. `search-service` reads it at start and
stops when it is not valid. After a change: `docker compose --profile apps restart search-service`.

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

## Data that survives

| Volume | Holds |
| --- | --- |
| `postgres-data` | The PostgreSQL databases |
| `redis-data` | The quota counters, the stored search results and their booking links, written every second |
| `prometheus-data` | 90 days of metrics, at most 1 GB, so that the times of real searches add up |

All survive a restart, `docker compose down` and a rebuild. `docker compose down -v` deletes them, **and with them the
quota counters start again from 0**. Ignav's own dashboard is the source of truth for the real allowance used: before
enabling real calls again, set `IGNAV_CALLS_ALREADY_USED` from it (see "Set the calls already used" in
`services/search-service/README.md`).

Redis keeps at most 80 MB of data. When it is full it removes stored results, which have an expiry, and never the
counters, which have none.

## Memory

| Container | Limit |
| --- | --- |
| PostgreSQL | 512 MB |
| Redis | 128 MB |
| Keycloak | 768 MB |
| Mailpit | 64 MB |
| WireMock stand-in of Ignav | 512 MB (heap 288 MB) |
| WireMock stand-ins of SerpApi and SkyRoute Air | 448 MB each (heap 288 MB) |
| api-gateway | 512 MB (heap 384 MB) |
| search-service | 832 MB (heap 384 MB) |
| provider-ignav | 512 MB (heap 256 MB) |
| frontend | 64 MB |
| Collector | 256 MB |
| Jaeger | 512 MB |
| Prometheus | 384 MB |
| Grafana | 384 MB |
| Total | 6,336 MB |
| k6, only while a load test runs | 256 MB, so 6,592 MB |

`scripts/verify.sh` fails when a container has no limit or the sum reaches 8,192 MB.

The limits of `search-service`, Grafana and the stand-ins leave at least 15% free above the memory their programs were seen
to need. Grafana and the stand-in of Ignav swapped with their earlier limits of 256 and 384 MB. A new Grafana container still
reaches its limit while it starts, because it fills the rest with copies of files, which the system takes back when needed;
its own programs use about 246 MB. The heap of the stand-ins is fixed, because a share of the container would grow with
its limit. `search-service` needed at most 704 MB in the load test. Its image sets `MALLOC_ARENA_MAX=2`, which
keeps the memory of the C library small; keep it when you change the image.

## Timeouts (total time, connect included)

| Caller to callee | Search | Booking link | Variable |
| --- | --- | --- | --- |
| `provider-ignav` to Ignav or the stand-in | 12 s | 6 s | `IGNAV_SEARCH_TIMEOUT_MS`, `IGNAV_LINK_TIMEOUT_MS` |
| `search-service` to `provider-ignav` | 12.3 s | 6.3 s | `PROVIDER_SEARCH_TIMEOUT_MS`, `PROVIDER_LINK_TIMEOUT_MS` |
| `search-service` to SerpApi and to SkyRoute Air | 4 s each | - | `PROVIDER_SERPAPI_TIMEOUT_MS`, `PROVIDER_SKYROUTE_AIR_TIMEOUT_MS` |
| `api-gateway` to `search-service` | 13.5 s | 13.5 s | `SEARCH_SERVICE_TIMEOUT_MS` |
| Browser to `api-gateway` | 15 s | 15 s | - |

Each inner limit fires first, and the time of a site includes its one retry. A container that stops gives its running requests 14 s to end, and Compose kills it after 20 s. The variables are in milliseconds and `scripts/verify.sh` checks their order. A
request waits at most 500 ms for one of the 50 connections between the gateway and `search-service`, then gets a `503`;
each use of Redis is abandoned after 200 ms.

## Verify

From the repository root:

```bash
bash scripts/verify.sh          # starts the stack; checks time limits, health, airports, a search, its trace, no typed airport text in traces, the comparison of three sites, the stored result, a round trip, booking links, the queries of the dashboard "Search across providers", a Redis restart, one site stopped and every site stopped
bash scripts/measure-search.sh  # cached search, airports, offer details, a known link, large results and 20 searches at once; prints p50 and p95 (local only)
```

Both stop before doing anything when real Ignav calls are on, or when they cannot tell.

The browser tests run against the same running stack, from the `frontend` folder: `npm run e2e` (see
`frontend/README.md`). They stop in the same way when real Ignav calls are on.

## Load test

`bash scripts/load-test.sh complete` or `short` runs k6 against a second stack made from this same file: Compose project,
network and volumes `skyroute-load`, settings from `tests/load/load.settings` instead of `.env`. Both stacks publish the
same ports, so stop yours first; the script says so when it is running and never stops it. It removes its own stack at the
end. Steps, targets and results are in `tests/load/README.md`.

`SKYROUTE_NETWORK` names the network (default `skyroute`). Only that script sets it.

## Health

Each service has a Docker health check and starts only when the service it calls is healthy
(stand-ins, then `provider-ignav`, then `search-service`, then `api-gateway`, then `frontend`). `search-service` waits only for Redis to
start, because it also runs without it. The Collector image
has no shell, so it has no Docker health check; `verify.sh` checks its health extension instead. A container
that is not healthy is named by `docker compose ps`.

A `frontend` that keeps restarting has refused `API_BASE_URL` or `OTLP_TRACES_URL`:
`docker compose --profile apps logs frontend` names the setting.

On Docker Desktop for Windows a running Grafana does not notice a new or changed dashboard file:
`docker compose --profile observability restart grafana` loads it.

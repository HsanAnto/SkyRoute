# Infrastructure Specification - u2-search-service

Inputs: `construction/u2-search-service/nfr-design/` (performance-design.md, security-design.md, scalability-design.md, reliability-design.md, observability-design.md, logical-components.md), `inception/domain-design/components.md`, `construction/u2-search-service/functional-design/functional-spec.md`, `inception/contract-design/contract-summary.md` (C1, C2, C7, C8), `infrastructure-design-questions.md`, `docs/08-infrastructure.md`.

Only what this Unit adds or changes is listed. Everything else in the local stack stays as phase 0 left it.

## Deployment

| Facet | Choice | Rationale |
| --- | --- | --- |
| Compute model | The existing `search-service` container, one instance, `apps` profile | Local only in this intent (NFR16.4) |
| Networking | Network `skyroute`; the service (8081, 9081) and Redis (6379) stay unpublished | NFR9.2 |
| Ingress | Through the gateway only, on three path patterns | NFR9.3 |
| Egress | `provider-ignav` and `redis` on the network; nothing outside it | NFR17.3 |
| Storage | New named volume `redis-data`, mounted at `/data` in Redis | NFR17.5 |
| Environments | `local` (also in CI) and `test` with Testcontainers; `aws` names its variables only | Team Code Style |
| IaC approach | The Compose file; no cloud resource | Team Deployment practice |
| Sizing | search-service 512 MB with a 384 MB heap, Redis 128 MB: both unchanged, so the stack total is unchanged | NFR16.1, NFR16.2 |

### search-service settings

| Variable | Local value | Use |
| --- | --- | --- |
| `REDIS_HOST`, `REDIS_PORT` | `redis`, `6379` | Store address |
| `EXCHANGE_RATES_FILE` | `/config/exchange-rates.yaml` | C7 file, mounted read-only from `infra/config/exchange-rates.yaml` |
| `PROVIDER_IGNAV_URL` | `http://provider-ignav:8091` (as today) | C2 address |
| `IGNAV_LIFETIME_TOTAL` | `1000` | Lifetime limit (BR5.2) |
| `IGNAV_DAILY_CAP` | `30` | Daily cap |
| `IGNAV_FAILED_CALL_CAP` | `30` | Failed calls a day (BR5.7) |

The three limits can be set from the shell when starting the stack, with these values as defaults; the load check raises the daily cap this way. Cache time, time limits and the 90 percent cut-off are settings in the service's configuration file.

Start order: `redis` started, `provider-ignav` healthy, then `search-service`. The stop grace period stays at the default 10 s, above the 5 s of the service.

## Infrastructure Services

| Service | Role | Configuration | Notes |
| --- | --- | --- | --- |
| Redis | cache and counters | Image unchanged. `--appendonly yes --appendfsync everysec --save ""`, `--maxmemory 80mb --maxmemory-policy volatile-ttl`, volume `redis-data` | Starting from the current container needs no migration: it holds no data today |
| api-gateway | entry point | Routes `/api/v1/airports`, `/api/v1/searches`, `/api/v1/offers/**`; pool `type: fixed`, `max-connections: 50`, `acquire-timeout: 500`; 1 s to connect; 4 s for the answer | The type must be set: the default, elastic, ignores the other two values, so today's limit of 10 has no effect either. Waiting too long answers `503 /problems/service-unavailable`: the error handler recognizes the pool's own timeout before the general one, which would answer `504` |
| Exchange-rate file | configuration | `version: "2026-12-21"`, `base: USD`, `USD: "1"`, `EUR: "0.90"`, `COP: "4000"` | Round, fixed values; prices converted with them are marked approximate |
| Airport snapshot | resource in the image | Rebuilt by hand with the steps beside the file | NFR10.2 |
| Load balancer, CDN, DNS, queues | - | Not used | |

### Time limits, inside to outside

| Caller to callee | Limit | On expiry |
| --- | --- | --- |
| provider-ignav to WireMock | 2 s (as today) | `502` to this service |
| search-service to Redis | 200 ms to connect, 200 ms per use | Redis counts as down |
| search-service to provider-ignav | 1 s to connect, 3 s in total | Never sent, or `TIMEOUT` |
| api-gateway to search-service | 500 ms for a pooled connection, then 1 s to connect, 4 s for the answer | `503`, `503`, `504` |
| Browser to api-gateway | 10 s (as today) | The page shows its error |

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
| --- | --- | --- | --- |
| Redis container and `redis-data` | U2 from this Unit on (the container came with U1) | U2, U7 | Only search-service uses it; prefixes `search:` and `quota:` |
| `infra/config/exchange-rates.yaml` | U2 | U2, U7, U11 | Mounted read-only; changed only by a pull request |
| api-gateway routes and pool | U1 | U2; later Units add their routes | Each Unit adds only its own paths |
| Compose file | U1 | All | This Unit edits only `redis`, `search-service` and `volumes` |

## Security of the change

- Redis now keeps data on disk: flight offers and counters, nothing personal or secret.
- Redis has no password. Any container on the network could change the counters; this is accepted for a local stack whose containers are all ours. The `aws` profile needs authentication and encryption in transit (phase 5).
- The change opens no port and adds no secret.

## Undoing the change

Revert the squash commit, then rebuild and restart: `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build`. The volume can stay: the earlier Redis settings ignore it. Do not use `docker compose down -v`, which deletes the counters.

## Documentation

| File | What is added |
| --- | --- |
| `infra/docker-compose/README.md` | The Redis volume; that `docker compose down -v` deletes it and resets the quota counters; that Ignav's own dashboard is the source of truth for the real allowance used; the new variables |
| `services/search-service/README.md` | Settings, tests, the steps to set a counter, to clear stored results and to switch Ignav to real calls |
| `docs/03`, `docs/04`, `docs/08` | Cache key, counters, failed-call limit, stored offer details, Redis persistence |

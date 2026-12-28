# Infrastructure Specification - u7-multi-provider-search

Inputs: `construction/u7-multi-provider-search/nfr-design/` (performance-design.md, security-design.md, scalability-design.md, reliability-design.md, observability-design.md, logical-components.md), `inception/domain-design/components.md`, `construction/u7-multi-provider-search/functional-design/functional-spec.md` (WF4, WF6), `inception/contract-design/contract-summary.md` (C1, C2, C8), `infrastructure-design-questions.md`, `docs/08-infrastructure.md`.

Only what this Unit adds or changes is listed. The rest of the local stack stays as U4 left it.

## Deployment

| Facet | Choice | Rationale |
| --- | --- | --- |
| Compute model | The existing containers, plus `serpapi-wiremock` and `skyroute-air-wiremock` in the `apps` profile, and `k6` in a new `load` profile | One stand-in for each site, so that U6 and U5 each replace one |
| Networking | The Compose network. The new containers publish no port. The name of the network becomes a setting with today's name as default | NFR9.1; two stacks must not share a network (NFR17.8) |
| Ingress | Through the gateway; its routes already cover the operations | No new route |
| Egress | None new | NFR17.6 |
| Storage | No new volume. k6 writes nothing to disk; the script keeps its output | NFR16.6 |
| Environments | `local` (also on GitHub) and `test`; `aws` names its variables only | Team Code Style |
| IaC approach | The Compose file; no cloud resource | Team Deployment practice |
| Sizing | See "Memory" | NFR16.1, NFR16.6 |

### Memory

| Container | Limit | Heap |
| --- | --- | --- |
| `search-service` | 832 MB, up from 512 (704 until the load test) | 384 MB, up from 224, set in its Dockerfile |
| `api-gateway` | 512 MB, as today | 384 MB, as today |
| `serpapi-wiremock`, `skyroute-air-wiremock` | 448 MB each | 288 MB, fixed |
| `ignav-wiremock` | 512 MB, up from 384 | 288 MB, fixed |
| `grafana` | 384 MB, up from 256 | - |
| `k6`, only during a load test | 256 MB | - |
| Whole stack | 6,336 MB; 6,592 MB during a load test | Under 8,192 MB |

### New and changed settings

Read by Compose from the shell or `infra/docker-compose/.env`, always with a default. None is a secret.

| Variable | Default | Container | Use |
| --- | --- | --- | --- |
| `IGNAV_CALLS_ALREADY_USED` | `0` | `search-service` | Real calls that the counter does not hold. The owner sets `2` (WF4) |
| `PROVIDER_SERPAPI_ACTIVE`, `PROVIDER_SKYROUTE_AIR_ACTIVE` | `true` | `search-service` | Switch a site off. Both go to `false` before real Ignav calls (NFR17.7) |
| `PROVIDER_SERPAPI_TIMEOUT_MS`, `PROVIDER_SKYROUTE_AIR_TIMEOUT_MS` | `4000` | `search-service` | Whole time for a site in one search |
| `SERPAPI_MONTHLY_LIMIT`, `SERPAPI_DAILY_CAP`, `SERPAPI_FAILED_CALL_CAP` | `250`, `30`, `30` | `search-service` | Limits of SerpApi, as those of Ignav |
| `SKYROUTE_NETWORK` | `skyroute` | - | Name of the network |

| Setting | Where |
| --- | --- |
| Addresses of the three sites | Fixed in the Compose file; not read from `.env` |
| Circuit (10 calls, 50%, 30 s), retry (2 s, 200 ms), weights (60, 30, 10) | `application.yml` of `search-service` |

Outside Compose the two new sites are off, so that a service started alone needs only Ignav's address.

An excerpt:

```yaml
PROVIDER_SERPAPI_ACTIVE: ${PROVIDER_SERPAPI_ACTIVE:-true}
PROVIDER_SERPAPI_URL: http://serpapi-wiremock:8080
IGNAV_CALLS_ALREADY_USED: ${IGNAV_CALLS_ALREADY_USED:-0}
```

## Infrastructure Services

| Service | Role | Configuration | Notes |
| --- | --- | --- | --- |
| `serpapi-wiremock` | simulated adapter of SerpApi, C2 | The image, 50 threads, no journal, short log and health check of Ignav's stand-in. Files in `wiremock/serpapi/` | Until U5 |
| `skyroute-air-wiremock` | simulated airline, C2 | The same. Files in `wiremock/skyroute-air/`. A scenario with the states working and failing | Until U6 |
| `ignav-wiremock` | simulated Ignav | New answers for the load test | The rest stays |
| `k6` | load generator | Image pinned to a version; reads `tests/load/` only | Started by the script, never by `up` |
| Redis | cache and counters | Unchanged | Same keys, now also for `SERPAPI` |
| Prometheus, Jaeger, Collector | measurements | Unchanged | - |
| Grafana | dashboards | One more file | See `monitoring-design.md` |
| Load balancer, CDN, DNS, queues | - | Not used | - |

`search-service` starts after the adapter and the two stand-ins are healthy, also when a site is switched off.

### Stand-in answers

| Route | Ignav | SerpApi | SkyRoute Air |
| --- | --- | --- | --- |
| Bogota to Barcelona | Its usual two offers | Two, one with the flights of Ignav's first offer at another price | One |
| Departures from Buenos Aires (EZE), kept for the load test | 50 offers, 3.6 s or 7.6 s | 50 offers, 1 to 2 s, 20 shared with Ignav | 50 offers, 100 ms |
| Any other route | As today | No offers | No offers |
| Offer details, live | - | - | The offer, or `410` |

- The first two rows have one answer for a one-way search and another for a round trip, chosen by the return date. In the round trip the shared flights are the same in both directions, otherwise they would not be grouped.
- The answer carries `realCall: false` for every site, so a reserved call is given back.
- The offers of SerpApi's stand-in have a link, so no link lookup is needed for them.
- The large answers for the last two steps are made by the script and removed with the stack.
- Broken bodies, wrong names and answers that never end are needed only by tests, which add them from code.

### Time limits, inside to outside

| Caller to callee | Search | Details, live | On expiry |
| --- | --- | --- | --- |
| provider-ignav to Ignav or its stand-in | 12 s | - | `502` |
| search-service to Redis | 200 ms per use | - | Redis counts as down |
| search-service to provider-ignav | 12.3 s, retry included | - | Ignav `TIMEOUT` |
| search-service to the other two | 4 s, retry included | 4 s | Site `TIMEOUT`; details `503` |
| api-gateway to search-service | 13.5 s | 13.5 s | `504` |
| Browser to api-gateway | 15 s | 15 s | The page shows its error |

## The stack of the load test

`scripts/load-test.sh` runs the same Compose file as a second project. The only exception is GitHub (`GITHUB_ACTIONS` is exactly `true`), where `short` uses the stack of the job. A general variable such as `CI` does not count, and `complete` always uses its own stack.

| Property | Your stack | Stack of the load test |
| --- | --- | --- |
| Project | `skyroute` | `skyroute-load` |
| Network | `skyroute` | `skyroute-load` |
| Volumes | `skyroute_...` | `skyroute-load_...`, removed at the end |
| Settings file | `infra/docker-compose/.env` | `tests/load/load.settings`, in the repository, no secret |
| Ports | As today | The same, so only one stack can run |
| Images | `skyroute/*:local` | The same names, built from the current code before the run |

The project name and settings file were tried with the installed Compose 5.8.1: both are taken from the environment, and the project, network and values change as expected.

After a run, this command starts your stack again, with new containers from the images just built: `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d`.

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
| --- | --- | --- | --- |
| Compose file | U1 | All | This Unit adds three services and edits `search-service` and the network name |
| `wiremock/serpapi/` | U7 | U5, U8 | U5 replaces the container by its adapter |
| `wiremock/skyroute-air/` | U7 | U6, U8 | U6 replaces the container by its service |
| `wiremock/ignav/` | U3 | U7, U8 | This Unit adds answers and changes none |
| Redis | U2 | U2, U3, U7 | Only `search-service` uses it |
| `tests/load/` and its script | U7 | U5, U6, U10 | Run again after U6 and U5 |

## Security of the change

- No secret, published port, permission or outbound access is added, and no control is removed.
- WireMock's administration address has no login. It can be reached only from the Compose network and from inside its container, as Ignav's today.
- Outside GitHub the load script works only on the project name written in it and never stops or changes another stack.

## Undoing the change

Revert the squash commits from the newest pull request back to the one to undo, then rebuild and restart: `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build --remove-orphans`. The new variables are then ignored. Counters and stored results keep their form. `IGNAV_CALLS_ALREADY_USED` also stops counting, so the lifetime total is 2 lower than the real one until it is set by hand. Do not use `down -v` on your stack, which deletes the counters.

## Documentation

| File | What changes |
| --- | --- |
| `infra/docker-compose/README.md` | New containers, memory, settings, the network name, the second stack |
| `infra/docker-compose/.env.example` | `IGNAV_CALLS_ALREADY_USED` and the two switches, with one line each |
| `services/search-service/README.md` | Sites, circuit, retry, weights, calls already used in place of writing the counter by hand |
| `services/api-gateway/README.md` | The search time and the internal header |
| `providers/provider-ignav/README.md` | New first step before real calls: set the two switches to `false` and create `search-service` again with `docker compose --profile apps up -d search-service`; then one search must list only Ignav. The step that sets the lifetime counter is replaced by `IGNAV_CALLS_ALREADY_USED`. Turning real calls off gets the reverse step, because `verify.sh` expects the three sites |
| `tests/load/README.md` | How to run both versions, what each step proves, the recorded results |
| `docs/03` to `docs/08`, `docs/learning/` | As listed in the functional specification; `docs/08` gets the containers and settings |

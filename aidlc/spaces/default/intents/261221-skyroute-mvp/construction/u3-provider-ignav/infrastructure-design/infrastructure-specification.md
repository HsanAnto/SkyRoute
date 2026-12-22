# Infrastructure Specification - u3-provider-ignav

Inputs: `construction/u3-provider-ignav/nfr-design/` (performance-design.md, security-design.md, scalability-design.md, reliability-design.md, observability-design.md, logical-components.md), `inception/domain-design/components.md`, `construction/u3-provider-ignav/functional-design/functional-spec.md` (WF4), `inception/contract-design/contract-summary.md` (C1, C2, C8), `infrastructure-design-questions.md`, `docs/08-infrastructure.md`.

Only what this Unit adds or changes is listed. The rest of the local stack stays as U2 left it.

## Deployment

| Facet | Choice | Rationale |
| --- | --- | --- |
| Compute model | The existing containers `provider-ignav`, `search-service`, `api-gateway` and `ignav-wiremock`, one of each, `apps` profile | Local only in this intent (NFR16.6) |
| Networking | Network `skyroute`; the adapter (8091, 9091) and the stand-in (8080) stay unpublished | NFR9.11 |
| Ingress | Through the gateway; the existing pattern `/api/v1/offers/**` covers the new operation | No new route |
| Egress | The adapter reaches `ignav-wiremock`, or `https://ignav.com` with real calls on. No other service calls outside the network, apart from what phase 0 left | NFR17.3 |
| Storage | No new volume. Links and claims go to Redis, inside its 80 MB | NFR16.7 |
| Environments | `local` (also in CI) and `test`; `aws` names its variables only | Team Code Style |
| IaC approach | The Compose file; no cloud resource | Team Deployment practice |
| Sizing | 512 MB for each service. The heap is 256 MB in the adapter and 224 MB in `search-service`, instead of 384 MB: Java also uses 165 to 240 MB outside the heap, and with 384 MB both filled their container. 384 MB for the stand-in, up from 256 MB. The stack total is 4,864 MB (both measured in the build) | NFR16.1 |

### New and changed settings

Read by Compose from the shell or `infra/docker-compose/.env`, always with a default.

| Variable | Default | Container | Use |
| --- | --- | --- | --- |
| `IGNAV_REAL_API` | `false` | `provider-ignav` | The switch. Only the exact text `true` turns real calls on |
| `IGNAV_API_KEY` | empty | `provider-ignav` | The key; ignored while the switch is off |
| `IGNAV_INCLUDE_AGENCIES` | `false` | `provider-ignav` | Agency fares and links |
| `IGNAV_SEARCH_TIMEOUT_MS`, `IGNAV_LINK_TIMEOUT_MS` | `3700`, `3200` | `provider-ignav` | Time limits towards Ignav |
| `PROVIDER_SEARCH_TIMEOUT_MS`, `PROVIDER_LINK_TIMEOUT_MS` | `4000`, `3500` | `search-service` | Time limits towards the adapter |
| `SEARCH_SERVICE_TIMEOUT_MS` | `5000` | `api-gateway` | Time limit of the `search-service` route |

| Setting | What happens |
| --- | --- |
| `IGNAV_BASE_URL` | Stays fixed in the Compose file to the stand-in; not read from `.env`. In real mode the adapter ignores it |
| `IGNAV_SEARCH_PATH`, `IGNAV_API_KEY_HEADER` | Removed |

An excerpt of the adapter's service:

```yaml
IGNAV_BASE_URL: http://ignav-wiremock:8080
IGNAV_REAL_API: ${IGNAV_REAL_API:-false}
IGNAV_API_KEY: ${IGNAV_API_KEY:-}
```

A refused start leaves the container restarting, because its policy is `unless-stopped`. `docker compose ps` shows it as not healthy, its log repeats the reason, and `search-service` does not start before it. The README says where to look.

### Going to real calls and back

The steps are WF4 of the functional specification. For the containers:

1. Edit `.env`, then `docker compose --profile apps up -d provider-ignav`. Compose recreates the adapter because its settings changed; `restart` would keep the old ones.
2. Clear the stored results with the command in `services/search-service/README.md`.

Switching never needs a rebuild and does not touch the counters.

## Infrastructure Services

| Service | Role | Configuration | Notes |
| --- | --- | --- | --- |
| Redis | cache, claims and counters | Unchanged | New keys `search:v2:`, `search:link:v1:`, `search:claim:v1:`, all with an expiry |
| `ignav-wiremock` | simulated Ignav | Same image and 50 threads. New: `--no-request-journal`, and `JAVA_OPTS` with 75% of the container's memory for Java | By default Java takes a quarter of 256 MB, and the journal keeps every answer: 20 answers of 5 MB would not fit |
| api-gateway | entry point | Route limit from `SEARCH_SERVICE_TIMEOUT_MS`; the global limit stays at 4 s | - |
| Load balancer, CDN, DNS, queues | - | Not used | - |

With 256 MB the stand-in still ran out of memory in the measurement, so its limit is 384 MB, and it keeps at most 1 KB of each answer for its log.

### Stand-in answers

They live in `infra/docker-compose/wiremock/ignav/` and follow Ignav's published specification, with its real paths. The old mapping of `/v1/flights/search` is removed.

| Request | Answer |
| --- | --- |
| One-way or round-trip search | Two offers, as today; the round trip has an inbound leg |
| BOG to SCL | The same after 1.5 s, for the 20 searches at once |
| Search on routes kept for tests | Empty answer, route not found, unusable itineraries, more than 200 itineraries |
| Link for the first offer's token | An airline link on `example.com` |
| Link for the second offer's token | No suitable link |
| Link for any other token | Token not known |

Answers with an error status, delays and broken bodies are needed only by tests, which add them from code. The answer of 5 MB is created by the measuring script (see `cicd-pipeline.md`).

### Time limits, inside to outside

| Caller to callee | Search | Link | On expiry |
| --- | --- | --- | --- |
| provider-ignav to Ignav or the stand-in | 1 s to connect, 3.7 s in total | 1 s, 3.2 s | `502` |
| search-service to Redis | 200 ms per use | 200 ms per use | Redis counts as down |
| search-service to provider-ignav | 1 s, 4 s | 1 s, 3.5 s | `503` |
| api-gateway to search-service | 500 ms for a connection, then 5 s for the answer | Same | `503`, `504` |
| Browser to api-gateway | 10 s | 10 s | The page shows its error |

## Shared Infrastructure

| Shared Resource | Owner Unit | Consumer Units | Access Boundary |
| --- | --- | --- | --- |
| Compose file | U1 | All | This Unit edits `provider-ignav`, `ignav-wiremock`, and one block of settings in `search-service` and `api-gateway` |
| `infra/docker-compose/wiremock/ignav/` | U3 from this Unit on | U3, U4 for its browser tests | Changed only with the adapter's tests passing |
| Redis | U2 | U2, U3, U7 | Only `search-service` uses it |
| Check of the mode in `scripts/` | U3 | U4 and later Units with checks that search | Called before anything else |

## Security of the change

- **The first secret of the project.** It exists in the owner's `.env` and in the environment of one container. Anyone who can run Docker on that machine can read it; this is accepted for a laptop. On AWS it comes from Secrets Manager (phase 5).
- `docker compose config` and `docker inspect` show the key in clear text. The README warns about it, and the scripts never print or save their output.
- `.env` is already ignored by Git, and gitleaks runs in CI.
- **Outbound access.** The container could already reach the internet, so nothing is opened. In stand-in mode no code calls outside.
- No port, volume, permission or existing control is removed.

## Undoing the change

Revert the squash commit, then rebuild and restart: `docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability up -d --build`. The earlier version fixes real calls off and ignores the new variables, so the key can stay in `.env` or be removed. New Redis entries end within 30 minutes. Do not use `down -v`, which deletes the counters.

## Documentation

| File | What changes |
| --- | --- |
| `infra/docker-compose/README.md` | New variables, time limits, the warning about `docker compose config`, a refused start |
| `infra/docker-compose/.env.example` | The names of the three Ignav settings, off and empty, with one line each. The time limits are only in the README |
| `providers/provider-ignav/README.md` | The switch, the key, costs, demo, how to go back; removed settings |
| `services/search-service/README.md`, `services/api-gateway/README.md` | Links and the shared counters; new time limits |
| `docs/02`, `docs/03`, `docs/04`, `docs/05`, `docs/08` | As listed in the functional specification; `docs/08` gets the new variables |

# Code Summary - u2-search-service

Plan: `code-generation-plan.md` (approved; Steps 1 to 18 and the runs of Step 19 built, completed by this summary, `source-manifest.json` and `traceability.json`). Test instructions: `unit-test-instructions.md`.

## Spikes (run before any production code)

| Spike | Outcome | Contradicts the design |
| --- | --- | --- |
| Time limiter | Stops the call at 3.0 s while waiting, connecting or reading a slow body, and frees the thread; log context and trace reach the virtual thread | No |
| Stored results in Redis | At the 80 MB limit only entries with an expiry are removed and the counter stays; a paused Redis fails after 203 ms | No. Two choices came from it: the first connection is made in the background, and commands are rejected while disconnected, because `replayFilter` alone did not prevent a repeat |
| Quota counters | 50 threads with one call left make one call with the script, and 50 calls with a separate read and write; the counter survives a restart | No |

Notes: `docs/learning/phase-1-time-limiter.md`, `phase-1-redis-stored-results.md`, `phase-1-quota-counters.md`. The spike code was removed.

## Files created, changed and removed

| Area | Paths |
| --- | --- |
| Contracts | `contracts/openapi/public-search.yaml`, `contracts/openapi/provider-internal.yaml`, `contracts/README.md` changed; `contracts/config/exchange-rates.schema.yaml` created |
| search-service | `services/search-service/src/`: domain (requests, offers, prices, limits, airports), application (`SearchFlights`, `GetOffer`, `SuggestAirports` and their ports), adapters for web, provider, Redis, reference data and telemetry, `config/`; `pom.xml`, README. The stub classes and their tests are removed |
| api-gateway | `services/api-gateway/src/`: three routes, fixed pool of 50, `GatewayProblemHandler`, `OfferErrorWebFilter`, `OfferPath`, `RoutingFailure`, telemetry; README |
| Local stack | `infra/config/exchange-rates.yaml`, `infra/docker-compose/docker-compose.yml`, its README, a delayed WireMock route |
| Scripts and CI | `scripts/verify.sh`, `scripts/measure-search.sh`, `.github/workflows/ci-search-service.yml` |
| Documentation | `docs/03`, `docs/04`, `docs/05`, `docs/08`, an amendment to ADR 0007, three learning notes |

`source-manifest.json` lists the paths. The three `mvnw.cmd` files Git shows as changed are not part of this Unit.

## Key implementation decisions

- A search reads the stored result first, takes one of 50 call places, reserves a call with one Lua script, calls the adapter under a 3 s limit, and then settles the reservation and stores the result together.
- The provider client must choose one of five call results (successful real, simulated, never sent, failed, uncertain), which decides how the reservation is settled.
- The text of each Lua script is sent every time, so a restarted Redis needs no second request.
- Airports: OurAirports, public domain, snapshot of 2026-12-21 with 4,009 airports.
- Versions: Lettuce 7.8.0, Spring Data Redis 4.2.1, Resilience4j 2.4.0, `redis:8.12.2-alpine`; Resilience4j's version comes from the Spring Cloud BOM.

## Test results

| Component | Tests | Line coverage | Floors |
| --- | --- | --- | --- |
| search-service | 363 of 363 pass | 96.9% overall, 96.8% domain | 70% / 80% met |
| api-gateway | 53 of 53 pass | 95.9% overall, 95.2% domain | 70% / 80% met |

`scripts/verify.sh`: 17 of 17 checks pass, on every run.

| `scripts/measure-search.sh`, full run | p50 | p95 | Max | Target |
| --- | --- | --- | --- | --- |
| Cached search (100) | 4 ms | 6 ms | 7 ms | p95 under 300 ms |
| Airports (100) | 4 ms | 4 ms | 5 ms | p95 under 200 ms |
| Offer details (100) | 4 ms | 4 ms | 6 ms | p95 under 200 ms |
| 20 searches at once | 1,526 ms | 1,545 ms | 1,556 ms | all `200`, under 3,800 ms |

Test first: the Red runs of Steps 4 to 8 were recorded, and all of them were compilation failures (the class did not exist yet), not failed assertions.

## Open points

1. **One unexplained failure of the load check.** Once in 23 bursts after the WireMock fix, 14 of 20 searches got `503`: `provider-ignav` reached its own 2 s limit towards the stand-in, which takes 1.5 s. It could not be reproduced. A busy computer is likely, not proven. `search-service` answered inside its limits. The 2 s limit belongs to `provider-ignav` (U3).
2. Failed simulated calls count toward the 30 failed calls a day, as designed. A few bad local runs can make Ignav show `SKIPPED_QUOTA` until the next UTC day.
3. `infra/docker-compose/.env.example` was not read or changed, because the project settings block it. The three `IGNAV_*` limits are in the Compose README and have defaults in the Compose file.
4. The status line of the root `README.md` still names phase 0.
5. `GatewayProblemHandler` imports the pool timeout class from a package internal to Reactor Netty, the only place where it exists. An upgrade could break the build, not the running service.

## Not run here

- SonarCloud, Trivy, gitleaks and the GitHub workflows: they run in CI only. NFR10.1 and the static-analysis part of NFR12.2 are not verified yet.
- Switching Ignav to real calls: the real adapter arrives in U3.
- The gateway's worst case of 5.5 s (wait for a connection plus a slow answer) was not measured as one request; its parts were (0.5 s and 4.1 s).
- The Prometheus query for offers left out had no data to show.

## Deviations from the plan

1. The WireMock stand-in runs with `--container-threads 50`: by default it served only 18 to 20 delayed requests at once, which failed the load check. The target and the time limits are unchanged.
2. The gateway gained `OfferErrorWebFilter` and `RoutingFailure`: routing errors carried the address, so offer IDs reached the spans of failed calls. It also reads the correlation ID from the parent span for failed calls.
3. `measure-search.sh` does not raise the daily cap, because simulated calls are given back; its header says when to raise it.
4. Pushing metrics to the Collector is off in `search-service`: Prometheus reads them, and the push failed every minute.
5. An answer whose `realCall` is missing or is not a boolean keeps its count, on the safe side.
6. ADR 0007 has an amendment with the reservation, the unknown outcome and the failed-call limit, all decided in the design of this Unit. The plan listed only `docs/03`, `04`, `05` and `08`.
7. The gateway answers any other routing failure of offer details with its own plain `500`, because the default handler writes the address, offer ID included, to the log.

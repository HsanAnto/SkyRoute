# provider-ignav

Adapter between SkyRoute and the Ignav flight search API. Spring Boot 4 (Web MVC) on Java 25.

It serves the internal provider contract C2 and translates it to Ignav's published API and back:

| C2 operation | Ignav operation |
| --- | --- |
| `POST /internal/v1/offers/search` | `POST /api/fares/one-way` or `/api/fares/round-trip` |
| `POST /internal/v1/offers/booking-link` | `POST /api/fares/booking-links` |

- An offer has booking type `REDIRECT`, the price as a decimal string in the currency Ignav states, one slice for each
  direction and a `bookingToken`. The link is not part of it: Ignav gives links in a separate call, which uses the
  allowance too, so `search-service` asks for one only when a traveler presses "Book on...".
- An itinerary that cannot be shown correctly is left out and counted by reason, among them those with more than 3 stops
  in one direction. Of an answer with more than 200 offers, the 200 cheapest are kept.
- Every answer says whether the call was real (`realCall`). When Ignav fails, answers badly or is too slow, the answer is
  `502 /problems/provider-error`; it has `realCall: true` when a request was sent to the
  real Ignav, also when no answer came back in time, because the call may have been charged.
- A token that Ignav no longer knows answers `410 /problems/offer-unavailable`, also with `realCall: true` after a real
  call. An invalid request answers
  `400 /problems/validation`.
- `X-Correlation-Id` is read (or created), echoed, logged as `correlationId` and added to spans as `correlation.id`. It
  is not sent to Ignav, and neither are the trace headers.
- No automated test calls the real Ignav; they use WireMock.

The adapter counts nothing and refuses nothing for quota: `search-service` reserves every call before it asks
([ADR 0007](../../docs/adr/0007-provider-quotas-in-search-service.md)). Do not call this adapter around it while real
calls are on.

Contract: `contracts/openapi/provider-internal.yaml` (C2).

## Ports

| Port | Use |
| --- | --- |
| 8091 | C2 API (not published in Compose; reached only by `search-service`) |
| 9091 | Management: `/actuator/health`, `/actuator/prometheus` |

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

On its own, from this folder (needs an Ignav stand-in on `http://localhost:8099`):

```bash
./mvnw spring-boot:run
```

## Configure

| Environment variable | Meaning | Default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `IGNAV_REAL_API` | The only switch for real calls. Exactly `true` turns them on, `false` keeps the stand-in | `false` |
| `IGNAV_API_KEY` | Your Ignav key; used only while real calls are on. Never commit it | empty |
| `IGNAV_BASE_URL` | Address of the stand-in; ignored while real calls are on | `http://localhost:8099` (`local`) |
| `IGNAV_INCLUDE_AGENCIES` | `true` also uses fares and links of travel agencies, not only those of airlines | `false` |
| `IGNAV_SEARCH_TIMEOUT_MS` | Total time for one search at Ignav, connect included | `12000` |
| `IGNAV_LINK_TIMEOUT_MS` | Total time for one link lookup at Ignav | `6000` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Connecting gets at most 1 s of each time limit. Keep each limit below the one of `search-service`
(`PROVIDER_SEARCH_TIMEOUT_MS` and `PROVIDER_LINK_TIMEOUT_MS`); `scripts/verify.sh` checks it.

### Where the key goes

Ignav's address, its paths and the name of the key header are fixed in the code, so no setting can send the key to
another place, and redirects are never followed. The key is not logged, traced or put in an error. It is in the
environment of this one container, so anyone who can run Docker on your machine can read it. `docker compose config` and
`docker inspect` print it: do not share their output.

### When it does not start

A missing key with real calls on, or a stand-in address that is empty or belongs to Ignav, stops the start. The last
lines of the log name the setting and how to correct it, never the key. In Compose the container keeps restarting and
`search-service` waits for it:

```bash
docker compose --profile apps ps provider-ignav
docker compose --profile apps logs --tail 20 provider-ignav
```

## Real calls

Ignav gives 1,000 free requests in total, once. SkyRoute stops at 90% of them, at 30 a day, and after 30 failed calls a
day that did not use the allowance (settings of `search-service`).

| Action | Calls to Ignav |
| --- | --- |
| A search | 1; 2 when the first fails within 2 s and is repeated |
| An equal search within 30 minutes, or offer details | 0 |
| The first press on "Book on..." of an offer | 1 |
| Another press on the same offer while its search is stored, or many at once | 0 |
| A press after a failed one, from 5 s later | 1 |

A call counts as soon as it is sent, also when it times out. It is given back only when Ignav was never reached.

### Turn them on

From `infra/docker-compose/`:

1. Switch the other two sites off, because they are stand-ins and their invented prices would be shown beside real ones.
   Set `PROVIDER_SERPAPI_ACTIVE=false` and `PROVIDER_SKYROUTE_AIR_ACTIVE=false` in `.env` and create `search-service`
   again:

   ```bash
   docker compose --profile apps up -d search-service
   ```

   Make one search on the page or through the gateway: the `providers` of its answer must list only `IGNAV`.
2. Put the key in `.env` as `IGNAV_API_KEY=...`. Git ignores that file.
3. Compare the usage on Ignav's account page with the lifetime counter, put the difference in `.env` as
   `IGNAV_CALLS_ALREADY_USED=...` and create `search-service` again: "Set the calls already used" in
   `services/search-service/README.md`. The counter itself is not written by hand.
4. Set `IGNAV_REAL_API=true` in `.env` and create the container again. `restart` would keep the old settings:

   ```bash
   docker compose --profile apps up -d provider-ignav
   docker compose --profile apps logs provider-ignav | grep "Ignav calls"
   ```

   The log line says whether real calls are on or go to the stand-in.

5. Clear the stored results with the command in `services/search-service/README.md`. Otherwise offers of the stand-in are
   shown as real until they expire.

`scripts/verify.sh` and `scripts/measure-search.sh` refuse to run while real calls are on.

### Turn them off

Set `IGNAV_REAL_API=false` in `.env`, then repeat the commands of steps 4 and 5. The key can stay. Only after
that, set `PROVIDER_SERPAPI_ACTIVE` and `PROVIDER_SKYROUTE_AIR_ACTIVE` back to `true` and create `search-service` again
as in step 1.

### Change the key

Replace it in `.env` and create the container again as in step 4. If it leaked, revoke it on Ignav's site first.

### What real calls showed (2026-12-22)

Ignav's documentation does not say everything the adapter assumes, so it was checked with 9 calls through the gateway.

| Call | Time at Ignav | Checked |
| --- | --- | --- |
| BOG to MAD, one way, 1 adult, USD | 3.58 s | 50 offers |
| The same with 2 adults | 3.63 s | The price is the total for all travelers |
| BOG to MIA, one way, USD | 3.13 s | 9 offers |
| BOG to MAD, round trip, COP | 7.64 s | Both directions, in COP |
| BOG to JFK, round trip, USD | 7.46 s | 33 offers |
| Two booking links | 2.87 s and 3.30 s | `https` addresses of airlines; they were not opened |

The other two, a round trip and a link, reached the former limits of 3.7 s and 3.2 s, which is why the limits are longer
now. The targets are 95% of the searches under 5 s one way and under 10 s round trip; Grafana's dashboard "Ignav response
times" shows how real searches do. It needs more searches than these before its 95% means much. Prometheus reads the times every
15 s, so wait that long after the last real search before turning real calls off, or its time is lost.

## Prometheus queries

At http://localhost:9090:

| Question | Query |
| --- | --- |
| Real calls in the last day, by operation and result | `sum by (operation, result) (increase(skyroute_ignav_calls_seconds_count{real="true"}[1d]))` |
| p95 of the calls to Ignav or its stand-in | `histogram_quantile(0.95, sum by (le, operation) (rate(skyroute_ignav_calls_seconds_bucket[5m])))` |
| p95 of the real searches of the last 30 days, by trip type | `histogram_quantile(0.95, sum by (le, trip) (increase(skyroute_ignav_calls_seconds_bucket{operation="search",real="true",result=~"success\|empty\|timeout"}[30d])))` |
| Share of the real round trips within 10 s | `sum(increase(skyroute_ignav_calls_seconds_bucket{operation="search",real="true",trip="round_trip",result=~"success\|empty\|timeout",le="10.0"}[30d])) / sum(increase(skyroute_ignav_calls_seconds_count{operation="search",real="true",trip="round_trip",result=~"success\|empty\|timeout"}[30d]))` |
| Itineraries left out, by reason | `sum by (reason) (increase(skyroute_ignav_left_out_total[1h]))` |

## Test

```bash
./mvnw test      # unit, WireMock, contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply
```

The stand-in's answers are in `infra/docker-compose/wiremock/ignav/`, the same files Compose uses. `StandInAnswersTest`
checks them against `src/test/resources/ignav/ignav-openapi-trimmed.yaml`, a copy of the part of Ignav's published
specification that SkyRoute uses. When Ignav changes its API, renew that copy by hand.

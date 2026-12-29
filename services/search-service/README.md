# search-service

Flight search of SkyRoute. Spring Boot 4 (Web MVC) on Java 25.

| Operation | What it does |
| --- | --- |
| `GET /api/v1/airports?query=` | Up to 10 airports by code, city or name, from a list in the image |
| `POST /api/v1/searches` | Checks the search, asks every site at the same time and answers one card for each flight in the requested currency, best first |
| `GET /api/v1/offers/{offerId}` | One offer in any of the three currencies: from the stored search, or asked live for SkyRoute Air, which is never stored |
| `POST /api/v1/offers/{offerId}/booking-link` | The booking link of an offer that has `bookingLinkOnRequest: true`; the provider is asked at most once |

| Site | Asked through | Time for a search | Stored | Limits |
| --- | --- | --- | --- | --- |
| Ignav | `provider-ignav` | 12.3 s | 30 minutes | Lifetime total, daily cap, failed calls |
| SerpApi | A stand-in until `provider-serpapi` exists | 4 s | 30 minutes | Monthly total, daily cap, failed calls |
| SkyRoute Air | A stand-in until `skyroute-air` exists | 4 s | Never: its seats change | None |

- The sites are asked at once and a failure of one does not touch the others: their offers are shown with status
  `PARTIAL`. When no site answers, the answer is `503 /problems/no-provider-available`.
- **One card for each flight.** Offers with the same carrier, flight number and departure in every flight are one card at
  the cheapest price; the others are in `alsoAvailableAt`, once for each site.
- **Order and tags.** The best offer comes first: price counts 60%, duration 30% and stops 10%, each compared with the
  best value in the answer. `tags` names the best, the cheapest and the fastest offer.
- **Retry.** A search call that fails within 2 s, because there is no connection, the connection is lost or the answer is a
  5xx, is made once more after 200 ms, inside the time of its site and with a reservation of its own. So one search can use
  two calls of an allowance. A connected site that does not answer in time is never asked again; links and live details
  are not repeated either.
- **Circuit.** When half of the last 10 calls to a site failed, it is not called for 30 s and shows `CIRCUIT_OPEN`. Then
  one call tries it: a good one closes the circuit, a failed one keeps it open for another 30 s. It is kept in memory, so
  a restart closes it.
- A successful answer of a site that is stored is kept in Redis for 30 minutes. An equal search is answered from there,
  with `fromCache: true`. A failed answer is never stored.
- Before each call to a site with limits the service reserves it in the quota counters, and afterwards it settles the
  reservation ([ADR 0007](../../docs/adr/0007-provider-quotas-in-search-service.md)): a real call that was sent stays
  counted, also after a timeout; one that never reached the provider is given back. When a limit is reached the site
  shows `SKIPPED_QUOTA`. When Redis cannot be reached only SkyRoute Air is called, because the allowance of the other
  sites cannot be checked.
- A link lookup is stopped after 6.3 s. Every time limit includes connecting.
- A link is looked up when it is asked for, because each lookup uses the same allowance as a search. It is reserved and
  settled in the same counters. At a limit the answer is `503 /problems/provider-paused`.
- Of many requests for the same offer at once, one calls the provider and the others wait for its answer. The link is
  kept as long as its search, so asking again needs no call. After a failure the same answer is given for 5 s.
- When the provider no longer knows the offer, the answer is `410` and the stored search is deleted, so that searching
  again gives current offers.
- Prices in another currency are converted with fixed rates and carry `approximatePrice: true`.
- `X-Correlation-Id` is read (or created), echoed, logged as `correlationId`, added to every span as
  `correlation.id`, Redis included, and forwarded to every site with the W3C trace context.
- Each site of a search has a span `provider.search`, and each call inside it a span `provider.call` with its `attempt`,
  so a retry is two calls in one trace. Each site also writes one log line, `provider outcome`, with its status, time,
  `attempts`, and the offers it `received`, left out and shown.
- The answer of a search, `200` or `503`, carries the internal header `X-Search-Summary`: `ONE_WAY` or `ROUND_TRIP`, then
  `LIVE` or `STORED`, for example `ONE_WAY;LIVE`. `STORED` means that every site that can be stored came from the store.
  `api-gateway` reads it to measure the search and removes it.

Contracts: `contracts/openapi/public-search.yaml` (C1, served), `contracts/openapi/provider-internal.yaml` (C2,
called) and `contracts/config/exchange-rates.schema.yaml` (C7, read at start).

## Ports

| Port | Use |
| --- | --- |
| 8081 | API (not published in Compose; reached through `api-gateway`) |
| 9081 | Management: `/actuator/health`, `/actuator/prometheus` |

The health check does not depend on Redis: without it, airports still answer.

## Start

With the whole stack, from `infra/docker-compose/`:

```bash
docker compose --profile apps --profile observability up -d
```

On its own, from this folder (needs `provider-ignav` on `http://localhost:8091` and a Redis on `localhost:6379`; the other
two sites are off outside Compose):

```bash
./mvnw spring-boot:run
```

## Configure

| Environment variable | Meaning | `local` default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `PROVIDER_IGNAV_URL` | Base URL of `provider-ignav` | `http://localhost:8091` |
| `PROVIDER_SERPAPI_ACTIVE`, `PROVIDER_SKYROUTE_AIR_ACTIVE` | Whether the site is asked; `true` in Compose | `false` |
| `PROVIDER_SERPAPI_URL`, `PROVIDER_SKYROUTE_AIR_URL` | Base URL of the site; needed when it is on | empty |
| `PROVIDER_SERPAPI_TIMEOUT_MS`, `PROVIDER_SKYROUTE_AIR_TIMEOUT_MS` | Total time for one search at the site, the retry included; for SkyRoute Air also for live details | `4000` |
| `REDIS_HOST`, `REDIS_PORT` | Address of Redis | `localhost`, `6379` |
| `EXCHANGE_RATES_FILE` | The rate file; the service does not start without a valid one | `../../infra/config/exchange-rates.yaml` |
| `IGNAV_LIFETIME_TOTAL` | Free Ignav calls in total; Ignav is skipped at 90% of it | `1000` |
| `IGNAV_CALLS_ALREADY_USED` | Calls of that total that the counter does not hold; see "Set the calls already used" | `0` |
| `IGNAV_DAILY_CAP` | Ignav calls per UTC day | `30` |
| `IGNAV_FAILED_CALL_CAP` | Failed calls per UTC day that did not use the allowance | `30` |
| `SERPAPI_MONTHLY_LIMIT` | SerpApi calls per UTC month; SerpApi is skipped at 90% of it | `250` |
| `SERPAPI_DAILY_CAP` | SerpApi calls per UTC day | `30` |
| `SERPAPI_FAILED_CALL_CAP` | Failed SerpApi calls per UTC day that did not use the allowance | `30` |
| `PROVIDER_SEARCH_TIMEOUT_MS` | Total time for one search at `provider-ignav`, the retry included | `12300` |
| `PROVIDER_LINK_TIMEOUT_MS` | Total time for one link lookup at an adapter | `6300` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Each time limit must be over 1 s, which connecting may take. A search needs at most 0.8 s more than its limit and a link
1 s more; keep both below `SEARCH_SERVICE_TIMEOUT_MS` of the gateway.

Fixed in `application.yml`: the 1 s to connect, the 30 minutes in the store, the 90% cut-off, the circuit, the retry and
the weights of the best offer. Each use of Redis is abandoned after 200 ms. A missing or wrong setting stops the start
with a message that names it. With every site off the service starts, and a search answers `503`. Logs are ECS JSON on
standard output. The service needs no secret.

**Memory.** The image sets a heap of 384 MB, and Compose gives the container 832 MB. The rest is memory outside the heap:
about 240 MB of the JVM, and what the C library keeps for its own pools. Their number grows with the processors, so the image
also sets `MALLOC_ARENA_MAX=2`; without it the service filled a container of 704 MB in the load test. With it the most was 704 of 832 MB
(`tests/load/README.md`).

The airport list is `src/main/resources/airports.tsv`. Its source, license and how to rebuild it are in
`airports-source.txt` beside it.

## Test

The tests need Docker: they start their own Redis, with the image of the Compose file. WireMock stands in for
the three sites; no test calls a real provider. `StandInFilesTest` checks the stand-ins of Compose for SerpApi and SkyRoute
Air (`infra/docker-compose/wiremock/`) against C2.

```bash
./mvnw test      # unit, integration, contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply
```

One test stops Redis for a real minute, so a full run takes a few minutes.

## Prometheus queries

The Grafana dashboard "Search across providers" shows most of these. By hand, at http://localhost:9090:

| Question | Query |
| --- | --- |
| Share of searches answered from the store | `sum(rate(skyroute_cache_reads_total{result="hit"}[5m])) / sum(rate(skyroute_cache_reads_total[5m]))` |
| Provider outcomes per minute | `sum by (provider, status) (rate(skyroute_provider_outcomes_total[5m])) * 60` |
| p95 of the calls to the adapter | `histogram_quantile(0.95, sum by (le, provider) (rate(skyroute_provider_search_seconds_bucket[5m])))` |
| Allowance used, as a share of the cut-off | `skyroute_quota_used / skyroute_quota_cutoff` |
| Offers left out, by reason | `sum by (reason) (increase(skyroute_offers_left_out_total[1h]))` |
| Offers that stay alone because their flight number has an unusual form | `sum by (provider) (increase(skyroute_offers_not_grouped_total[1h]))` |
| Second calls to a site | `sum by (provider) (increase(skyroute_provider_retries_total[1h]))` |
| Sites that are left alone now | `skyroute_circuit_state{state="open"} == 1` |
| Requests for booking links per minute, by result | `sum by (provider, result) (rate(skyroute_booking_link_presses_total[5m])) * 60` |
| p95 of the requests for booking links | `histogram_quantile(0.95, sum by (le) (rate(skyroute_booking_link_duration_seconds_bucket[5m])))` |
| Failed uses of Redis | `sum by (operation) (increase(skyroute_redis_failures_total[5m]))` |

`skyroute_quota_used` has gaps, not zeros, while Redis cannot be read. `skyroute_circuit_state` is 1 for the present state
of a site (`closed`, `open` or `trial`) and 0 for the others. The time of the whole search is measured by `api-gateway`.

## Owner tasks

Run them from `infra/docker-compose/` with the stack up.

### See the counters

The counters of a provider are one hash without expiry: `lifetime`, `month:yyyy-MM`, `day:yyyy-MM-dd` and
`failed:yyyy-MM-dd`, all in UTC. Searches and link lookups share them.

```bash
docker compose exec redis redis-cli HGETALL quota:IGNAV
docker compose exec redis redis-cli HGETALL quota:SERPAPI
```

A missing counter counts as 0.

### Set the calls already used

Ignav may have received calls that the `lifetime` counter does not hold: some made outside SkyRoute, or all of them when
the counters were lost. Put their number in `.env` as `IGNAV_CALLS_ALREADY_USED`:

```text
IGNAV_CALLS_ALREADY_USED = usage on Ignav's own page - lifetime counter
```

With 9 on Ignav's page and 7 in the counter it is 2. After a loss of the counters it is Ignav's whole figure. Do it
**before** real calls are enabled, with real calls off while you compare, and create the service again:

```bash
docker compose --profile apps up -d search-service
```

The number is added to the counter wherever the lifetime total is used, `skyroute_quota_used` included, and is never
written to Redis. The other counters do not change. Do not also write the counter by hand: the same calls would count
twice. At 90% of the total or more the service starts, logs `calls already used reach the cut-off` and skips Ignav.

### Clear only the stored results and links

```bash
docker compose exec redis sh -c "redis-cli --scan --pattern 'search:*' | xargs -r redis-cli DEL"
```

The counters stay. Never use `FLUSHALL` or `FLUSHDB`: they delete the counters too.

### Switch Ignav to real calls

The steps, what each action costs and how to go back are in "Real calls" of `providers/provider-ignav/README.md`. Three of
them are done here: switch the other two sites off, set the calls already used before, and clear the stored results and
links after. Without the first and the last, simulated offers are shown beside real ones.

When a limit was reached and the adapter goes back to simulated calls, Ignav stays skipped: the service cannot know
that the next call will be simulated.

### Raise a limit

Set the variable in your shell and start the service again:

```bash
IGNAV_DAILY_CAP=60 docker compose --profile apps up -d search-service
```

Many searches at once each hold a reservation, simulated ones too, so a load test above 30 at once needs a higher cap. `scripts/load-test.sh` sends at most 20 (`tests/load/README.md`).

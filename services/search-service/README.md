# search-service

Flight search of SkyRoute. Spring Boot 4 (Web MVC) on Java 25.

| Operation | What it does |
| --- | --- |
| `GET /api/v1/airports?query=` | Up to 10 airports by code, city or name, from a list in the image |
| `POST /api/v1/searches` | Checks the search, asks each provider and answers the offers in the requested currency, cheapest first |
| `GET /api/v1/offers/{offerId}` | One offer of a stored search, in any of the three currencies; no provider is called |

Phase 1 has one provider, Ignav, behind `provider-ignav`. Comparison across providers, retries and the circuit
breaker arrive in phase 2.

- A successful answer is stored in Redis for 30 minutes. An equal search is answered from there, with
  `fromCache: true`. A failed answer is never stored.
- Before each call the service reserves it in the quota counters, and afterwards it settles the reservation
  ([ADR 0007](../../docs/adr/0007-provider-quotas-in-search-service.md)). When a limit is reached the provider
  shows `SKIPPED_QUOTA`. When Redis cannot be reached no provider is called, because its allowance cannot be checked.
- A call to the adapter is stopped after 3 s, connect included. When no provider answers, the search answers
  `503 /problems/no-provider-available`.
- Prices in another currency are converted with fixed rates and carry `approximatePrice: true`.
- `X-Correlation-Id` is read (or created), echoed, logged as `correlationId`, added to every span as
  `correlation.id`, Redis included, and forwarded to `provider-ignav` with the W3C trace context.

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

On its own, from this folder (needs `provider-ignav` on `http://localhost:8091` and a Redis on `localhost:6379`):

```bash
./mvnw spring-boot:run
```

## Configure

| Environment variable | Meaning | `local` default |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `local`, `test` or `aws` (phase 5) | `local` |
| `PROVIDER_IGNAV_URL` | Base URL of `provider-ignav` | `http://localhost:8091` |
| `REDIS_HOST`, `REDIS_PORT` | Address of Redis | `localhost`, `6379` |
| `EXCHANGE_RATES_FILE` | The rate file; the service does not start without a valid one | `../../infra/config/exchange-rates.yaml` |
| `IGNAV_LIFETIME_TOTAL` | Free Ignav calls in total; Ignav is skipped at 90% of it | `1000` |
| `IGNAV_DAILY_CAP` | Ignav calls per UTC day | `30` |
| `IGNAV_FAILED_CALL_CAP` | Failed Ignav calls per UTC day | `30` |
| `OTLP_TRACES_ENDPOINT` | OTLP HTTP traces endpoint of the Collector | `http://localhost:4318/v1/traces` |

Fixed in `application.yml`: the 3 s limit per call with a 1 s connect limit inside it, the 30 minutes in the store and
the 90% cut-off. Each use of Redis is abandoned after 200 ms. A missing or wrong setting stops the start with a message
that names it. Logs are ECS JSON on standard output. The service needs no secret.

The airport list is `src/main/resources/airports.tsv`. Its source, license and how to rebuild it are in
`airports-source.txt` beside it.

## Test

The tests need Docker: they start their own Redis, with the image of the Compose file. WireMock stands in for
`provider-ignav`; no test calls a real provider.

```bash
./mvnw test      # unit, integration, contract and ArchUnit tests
./mvnw verify    # tests plus JaCoCo coverage check: 70% lines overall, 80% lines in the domain package
./mvnw spotless:apply
```

One test stops Redis for a real minute, so a full run takes a few minutes.

## Prometheus queries

At http://localhost:9090:

| Question | Query |
| --- | --- |
| Share of searches answered from the store | `sum(rate(skyroute_cache_reads_total{result="hit"}[5m])) / sum(rate(skyroute_cache_reads_total[5m]))` |
| Provider outcomes per minute | `sum by (provider, status) (rate(skyroute_provider_outcomes_total[5m])) * 60` |
| p95 of the calls to the adapter | `histogram_quantile(0.95, sum by (le, provider) (rate(skyroute_provider_search_seconds_bucket[5m])))` |
| Allowance used, as a share of the cut-off | `skyroute_quota_used / skyroute_quota_cutoff` |
| Offers left out, by reason | `sum by (reason) (increase(skyroute_offers_left_out_total[1h]))` |
| Failed uses of Redis | `sum by (operation) (increase(skyroute_redis_failures_total[5m]))` |

`skyroute_quota_used` has gaps, not zeros, while Redis cannot be read.

## Owner tasks

Run them from `infra/docker-compose/` with the stack up.

### See or set a counter

The counters of a provider are one hash without expiry: `lifetime`, `month:yyyy-MM`, `day:yyyy-MM-dd` and
`failed:yyyy-MM-dd`, all in UTC.

```bash
docker compose exec redis redis-cli HGETALL quota:IGNAV
docker compose exec redis redis-cli HSET quota:IGNAV lifetime 120
```

If the counters were lost, set `lifetime` to the usage Ignav's own dashboard shows **before** real calls are enabled.
A missing counter counts as 0, which would allow calls that the allowance no longer has.

### Clear only the stored results

```bash
docker compose exec redis sh -c "redis-cli --scan --pattern 'search:*' | xargs -r redis-cli DEL"
```

The counters stay. Never use `FLUSHALL` or `FLUSHDB`: they delete the counters too.

### Switch Ignav to real calls

The adapter that understands the real Ignav API arrives with story F1-3; until then keep the stand-in.

1. Check `lifetime` against Ignav's dashboard, as above.
2. Change the settings of `provider-ignav` (`IGNAV_BASE_URL`, `IGNAV_REAL_API=true`, and `IGNAV_API_KEY` from your shell,
   never from a file in Git); see its README. Restart it.
3. Clear the stored results, or simulated offers are shown as real for up to 30 minutes.

When a limit was reached and the adapter goes back to simulated calls, Ignav stays skipped: the service cannot know
that the next call will be simulated.

### Raise a limit

Set the variable in your shell and start the service again:

```bash
IGNAV_DAILY_CAP=60 docker compose --profile apps up -d search-service
```

Many searches at once each hold a reservation, simulated ones too, so a load test above 30 at once needs a higher cap.

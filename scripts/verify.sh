#!/usr/bin/env bash
# End-to-end check of the local Compose stack (Git Bash or Linux).
#
#   bash scripts/verify.sh
#
# Steps: real Ignav calls are off, order of the time limits, memory limits, start core (healthy within 180 s), start
# apps and observability (healthy within 5 minutes), Redis memory settings, airports, search through the gateway without
# its internal header, only simulated calls, its trace in Jaeger by correlation ID, no typed airport text in the traces,
# a comparison of the three sites and its trace with a call to each, the live details of SkyRoute Air, the same search
# from the store and its offer details, a round trip, booking links on request, every query of the dashboard "Search
# across providers", counters and recovery after a Redis restart, partial answer with the adapter stopped and no answer
# with every site stopped, container memory use. Exits non-zero on any failure. The stack is left running; tear it down
# with
#   docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability down
#
# It stops before anything else when real Ignav calls are on, or when it cannot tell (scripts/require-stand-in.sh), and
# when a file copied on purpose between services differs from its original (scripts/check-copied-files.sh).
#
# The steps that need Redis start again when Redis was too slow for the service meanwhile (scripts/redis-keeps-up.sh).
#
# In Redis it deletes only the stored results and links (keys that start with search:) and its own hash quota:VERIFY. The quota
# counters of the providers are not touched.
#
# Environment: VERIFY_SKIP_PREPARE=1 skips building and pulling images before the timed start (CI does both in
# earlier steps). GATEWAY_URL, JAEGER_URL and PROMETHEUS_URL override the published addresses. Without GATEWAY_URL the
# gateway address uses the host port Compose actually published (GATEWAY_PORT from the shell or
# infra/docker-compose/.env, default 8080), read with `docker compose port` once the stack is up.
set -euo pipefail

cd "$(dirname "$0")/.."

# shellcheck source=scripts/require-stand-in.sh
. scripts/require-stand-in.sh
# shellcheck source=scripts/redis-keeps-up.sh
. scripts/redis-keeps-up.sh
printf '== Real Ignav calls\n'
require_stand_in || exit 1
printf '\n== Files copied between services\n'
bash scripts/check-copied-files.sh || exit 1

COMPOSE_FILE="infra/docker-compose/docker-compose.yml"
GATEWAY_URL="${GATEWAY_URL:-}"
JAEGER_URL="${JAEGER_URL:-http://127.0.0.1:16686}"
PROMETHEUS_URL="${PROMETHEUS_URL:-http://127.0.0.1:9090}"
DASHBOARD="infra/docker-compose/grafana/dashboards/search-across-providers.json"
MEMORY_CEILING_MB=8192
CORE_BUDGET_S=180
APPS_BUDGET_S=300
TRACE_POLL_INTERVAL_S=2
TRACE_POLL_MAX_S=30
REDIS_RECOVERY_S=10
# Two readings of Prometheus, which reads every 15 s, and some room.
METRICS_MAX_S=45

FAILURES=0
WORK_DIR="$(mktemp -d)"
# When the script stops in the middle of checks that with_redis runs, what they printed is still in this file.
trap '[ ! -f "$WORK_DIR/checks" ] || cat "$WORK_DIR/checks"; rm -rf "$WORK_DIR"' EXIT

core() { docker compose -f "$COMPOSE_FILE" "$@"; }
stack() { docker compose -f "$COMPOSE_FILE" --profile apps --profile observability "$@"; }

pass() { printf 'PASS  %s\n' "$*"; }
fail() {
  printf 'FAIL  %s\n' "$*" >&2
  FAILURES=$((FAILURES + 1))
}
step() { printf '\n== %s\n' "$*"; }

hex() {
  local out=""
  while [ "${#out}" -lt "$1" ]; do out="${out}$(printf '%04x' "$RANDOM")"; done
  printf '%s' "${out:0:$1}"
}

# A lowercase UUID v4 (C8).
new_correlation_id() {
  printf '%s-%s-4%s-%x%s-%s' "$(hex 8)" "$(hex 4)" "$(hex 3)" $((8 + RANDOM % 4)) "$(hex 3)" "$(hex 12)"
}

# Lists every service that is not healthy (or not running when it has no health check). Prints nothing when all are.
# Only the services of the given compose function's profiles count: `ps --all` alone would also list containers of
# other profiles left over from an earlier run.
unhealthy_services() {
  local compose_fn="$1" services
  services="$("$compose_fn" config --services)"
  # shellcheck disable=SC2086 # one argument per service name
  "$compose_fn" ps --all --format '{{.Service}} {{.State}} {{.Health}}' $services | while read -r service state health; do
    if [ "$state" != "running" ]; then
      printf '%s (%s)\n' "$service" "$state"
    elif [ -n "${health:-}" ] && [ "$health" != "healthy" ]; then
      printf '%s (%s)\n' "$service" "$health"
    fi
  done
}

# Waits until every service of the given compose function is healthy, within a budget counted from $2.
wait_healthy() {
  local compose_fn="$1" started="$2" budget="$3" label="$4" pending
  while true; do
    pending="$(unhealthy_services "$compose_fn")"
    if [ -z "$pending" ]; then
      pass "$label healthy after $((SECONDS - started)) s (budget ${budget} s)"
      return 0
    fi
    if [ $((SECONDS - started)) -ge "$budget" ]; then
      fail "$label not healthy within ${budget} s; unhealthy containers:"
      printf '%s\n' "$pending" | sed 's/^/      /' >&2
      return 1
    fi
    sleep 2
  done
}

redis_cli() { core exec -T redis redis-cli "$@" | tr -d '\r'; }

# The keys of the stored results, links and claims.
stored_keys() { redis_cli --scan --pattern 'search:*' </dev/null; }

# Deletes the keys it reads, and never a key that is not a stored result, link or claim.
forget_keys() {
  while read -r key; do
    case "$key" in search:*) redis_cli DEL "$key" </dev/null >/dev/null ;; esac
  done
}

# An earlier run leaves its results in the volume, and they would hide the adapter.
clear_stored_results() { stored_keys | forget_keys; }

# How many uses of Redis failed or took over 200 ms since search-service started, from its metrics, which are read inside
# its container because no port is published. Prints nothing when they cannot be read.
redis_failures() {
  stack exec -T search-service bash -c \
    'exec 3<>/dev/tcp/127.0.0.1/9081 && printf "GET /actuator/prometheus HTTP/1.0\r\n\r\n" >&3 && cat <&3' </dev/null \
    2>/dev/null | tr -d '\r' | awk '
      /^skyroute_redis_failures_total\{/ { sum += $NF; found = 1 }
      END { if (found) printf "%d\n", sum }' || true
}

# GETs a path of the public API, with the given correlation ID when there is one. Sets STATUS and BODY.
get() {
  STATUS="$(curl -sS -o "$WORK_DIR/body" -w '%{http_code}' --max-time 15 ${2:+-H "X-Correlation-Id: $2"} \
    "$GATEWAY_URL$1" || true)"
  BODY="$(cat "$WORK_DIR/body" 2>/dev/null || true)"
}

# Asks for the booking link of an offer. Sets STATUS and BODY.
press() {
  STATUS="$(curl -sS -o "$WORK_DIR/body" -w '%{http_code}' --max-time 15 -X POST \
    "$GATEWAY_URL/api/v1/offers/$1/booking-link" || true)"
  BODY="$(cat "$WORK_DIR/body" 2>/dev/null || true)"
}

# The calls to Ignav or its stand-in that the adapter has counted since it started, from its metrics, which are read
# inside its container because no port is published. Arguments: a text each line must have.
adapter_calls() {
  stack exec -T provider-ignav bash -c \
    'exec 3<>/dev/tcp/127.0.0.1/9091 && printf "GET /actuator/prometheus HTTP/1.0\r\n\r\n" >&3 && cat <&3' </dev/null \
    | tr -d '\r' | awk -v wanted="$1" '
      /^skyroute_ignav_calls_seconds_count\{/ && index($0, wanted) { sum += $NF }
      END { printf "%d\n", sum }'
}

# Prints the traces with this correlation ID. Jaeger v2 serves only the api_v3 query API (OTLP JSON); service names are
# resource attributes.
traces_of() {
  curl -sS --max-time 5 -G "$JAEGER_URL/api/v3/traces" \
    --data-urlencode "query.service_name=api-gateway" \
    --data-urlencode "query.attributes={\"correlation.id\":\"$1\"}" \
    --data-urlencode "query.start_time_min=$(date -u -d '-10 minutes' +%Y-%m-%dT%H:%M:%SZ)" \
    --data-urlencode "query.start_time_max=$(date -u -d '+1 minute' +%Y-%m-%dT%H:%M:%SZ)" \
    --data-urlencode "query.search_depth=5" || true
}

# Counts the spans of a kind in these traces: 2 is a server span and 3 a client span.
spans_of_kind() { printf '%s' "$1" | { grep -o -E "\"kind\": *$2\b" || true; } | wc -l | tr -d ' '; }

# Whether these traces have a span with this name for this site. Each span is put on a line of its own first.
has_site_span() {
  printf '%s' "$1" | tr -d '\n' | sed 's/{ *"traceId"/\n&/g' \
    | grep -E "\"name\": *\"$2\"" | grep -E "\"stringValue\": *\"$3\"" >/dev/null
}

# The queries of the dashboard, one on each line: the panel and the letter of the query, a tab, the query. In the file
# every title, letter and query is on a line of its own.
dashboard_queries() {
  tr -d '\r' <"$DASHBOARD" | awk '
    function text(line) {
      sub(/^[^:]*: *"/, "", line); sub(/",?$/, "", line); gsub(/\\"/, "\"", line)
      return line
    }
    /^ *"title": / { title = text($0) }
    /^ *"refId": / { letter = text($0) }
    /^ *"expr": / { printf "%s / %s\t%s\n", title, letter, text($0) }'
}

# The queries that may have no data in this check, each with its reason. Prints nothing for all the others.
why_no_data() {
  case "$1" in
    'Retries, offers not grouped and offers left out / C') printf 'the stand-ins send no offer that has to be left out' ;;
  esac
}

# Says whether the last search answer kept the header that only the gateway may see (C8).
check_summary_is_hidden() {
  if grep -q -i '^x-search-summary:' "$WORK_DIR/headers"; then
    fail "the answer $STATUS has the internal header X-Search-Summary"
  else
    pass "the answer $STATUS does not have the internal header X-Search-Summary"
  fi
}

# POSTs a search from BOG with the given correlation ID, the given number of days ahead (30 when absent), to the given
# airport (MAD when absent), and back the given number of days ahead (one way when absent). Sets STATUS, BODY and
# ECHOED_ID.
search() {
  local correlation_id="$1" destination="${3:-MAD}" departure back=""
  departure="$(date -u -d "+${2:-30} days" +%F)"
  if [ -n "${4:-}" ]; then back="\"returnDate\":\"$(date -u -d "+$4 days" +%F)\","; fi
  STATUS="$(curl -sS -o "$WORK_DIR/body" -D "$WORK_DIR/headers" -w '%{http_code}' --max-time 15 \
    -H 'Content-Type: application/json' -H "X-Correlation-Id: $correlation_id" \
    --data "{\"origin\":\"BOG\",\"destination\":\"$destination\",\"departureDate\":\"$departure\",$back\"passengers\":{\"adults\":1},\"cabin\":\"ECONOMY\",\"currency\":\"USD\"}" \
    "$GATEWAY_URL/api/v1/searches" || true)"
  BODY="$(cat "$WORK_DIR/body" 2>/dev/null || true)"
  ECHOED_ID="$(grep -i '^x-correlation-id:' "$WORK_DIR/headers" 2>/dev/null | head -n 1 | cut -d: -f2- | tr -d ' \r' || true)"
}

# Whether the entry of a site in BODY has this status and this fromCache. Arguments: site, status, true or false.
site_is() {
  printf '%s' "$BODY" | grep -q "\"provider\":\"$1\",\"status\":\"$2\",\"offers\":[0-9]*,\"fromCache\":$3"
}

# How many times a text is in BODY.
count_in_body() { printf '%s' "$BODY" | { grep -o "$1" || true; } | wc -l | tr -d ' '; }

# ------------------------------------------------------------------------------------------------ time limits
step "Time limits (each shorter than the one of its caller)"
# Only these seven lines are kept: the resolved settings include the Ignav key.
time_limits="$(stack config | tr -d '\r' | sed -n -E \
  's/^ +((IGNAV|PROVIDER)_(SEARCH|LINK|SERPAPI|SKYROUTE_AIR)_TIMEOUT_MS|SEARCH_SERVICE_TIMEOUT_MS): *"?([0-9]+)"?$/\1 \4/p')"
limit() { printf '%s\n' "$time_limits" | sed -n "s/^$1 //p"; }
ignav_search="$(limit IGNAV_SEARCH_TIMEOUT_MS)"
ignav_link="$(limit IGNAV_LINK_TIMEOUT_MS)"
provider_search="$(limit PROVIDER_SEARCH_TIMEOUT_MS)"
provider_link="$(limit PROVIDER_LINK_TIMEOUT_MS)"
serpapi_limit="$(limit PROVIDER_SERPAPI_TIMEOUT_MS)"
air_limit="$(limit PROVIDER_SKYROUTE_AIR_TIMEOUT_MS)"
gateway_limit="$(limit SEARCH_SERVICE_TIMEOUT_MS)"
if [ -z "$ignav_search" ] || [ -z "$ignav_link" ] || [ -z "$provider_search" ] || [ -z "$provider_link" ] \
  || [ -z "$serpapi_limit" ] || [ -z "$air_limit" ] || [ -z "$gateway_limit" ]; then
  fail "a time limit is missing in the Compose settings, or is not a number"
else
  # Besides the call, search-service uses Redis for at most 800 ms in a search and 1,000 ms in a press.
  if [ "$ignav_search" -lt "$provider_search" ] && [ $((provider_search + 800)) -lt "$gateway_limit" ]; then
    pass "search: $ignav_search < $provider_search, and $provider_search + 800 < $gateway_limit ms"
  else
    fail "search: expected $ignav_search < $provider_search and $provider_search + 800 < $gateway_limit ms"
  fi
  for site_limit in "SerpApi $serpapi_limit" "SkyRoute_Air $air_limit"; do
    if [ $((${site_limit#* } + 800)) -lt "$gateway_limit" ]; then
      pass "search, ${site_limit% *}: ${site_limit#* } + 800 < $gateway_limit ms"
    else
      fail "search, ${site_limit% *}: expected ${site_limit#* } + 800 < $gateway_limit ms"
    fi
  done
  if [ "$ignav_link" -lt "$provider_link" ] && [ $((provider_link + 1000)) -lt "$gateway_limit" ]; then
    pass "link: $ignav_link < $provider_link, and $provider_link + 1000 < $gateway_limit ms"
  else
    fail "link: expected $ignav_link < $provider_link and $provider_link + 1000 < $gateway_limit ms"
  fi
fi

# ------------------------------------------------------------------------------------------------ memory limits
step "Memory limits (every container limited, sum under ${MEMORY_CEILING_MB} MB)"
memory_report="$(stack config | awk '
  function to_bytes(v,   n, u) {
    gsub(/"/, "", v)
    n = v + 0
    u = tolower(substr(v, length(v)))
    if (u == "k") return n * 1024
    if (u == "m") return n * 1024 * 1024
    if (u == "g") return n * 1024 * 1024 * 1024
    return n
  }
  /^services:/ { in_services = 1; next }
  /^[^ ]/ { in_services = 0 }
  in_services && /^  [A-Za-z0-9_.-]+:$/ { name = $1; sub(/:$/, "", name); count++; order[count] = name; limit[name] = 0; next }
  in_services && /^    mem_limit:/ { limit[name] = to_bytes($2) }
  END {
    total = 0; missing = ""
    for (i = 1; i <= count; i++) {
      s = order[i]
      if (limit[s] <= 0) missing = missing " " s
      total += limit[s]
      printf "      %-22s %6d MB\n", s, limit[s] / 1048576
    }
    printf "TOTAL %d\n", total / 1048576
    printf "MISSING%s\n", missing
  }')"
printf '%s\n' "$memory_report" | grep -v '^TOTAL\|^MISSING'
total_mb="$(printf '%s\n' "$memory_report" | sed -n 's/^TOTAL //p')"
missing="$(printf '%s\n' "$memory_report" | sed -n 's/^MISSING//p')"
if [ -n "${missing// /}" ]; then
  fail "containers without a memory limit:$missing"
elif [ "$total_mb" -ge "$MEMORY_CEILING_MB" ]; then
  fail "memory limits sum to ${total_mb} MB, not under ${MEMORY_CEILING_MB} MB"
else
  pass "memory limits sum to ${total_mb} MB"
fi

# ------------------------------------------------------------------------------------------------ images
if [ "${VERIFY_SKIP_PREPARE:-0}" != "1" ]; then
  step "Preparing images (not timed)"
  stack build
  stack pull --ignore-buildable --quiet
fi

# ------------------------------------------------------------------------------------------------ start
step "Starting core"
core_started=$SECONDS
core up -d
wait_healthy core "$core_started" "$CORE_BUDGET_S" "core" || exit 1

step "Starting apps and observability"
apps_started=$SECONDS
if ! stack up -d; then
  fail "docker compose up reported an error"
fi
wait_healthy stack "$apps_started" "$APPS_BUDGET_S" "apps and observability" || exit 1

if [ -z "$GATEWAY_URL" ]; then
  gateway_binding="$(stack port api-gateway 8080 || true)"
  GATEWAY_URL="http://127.0.0.1:${gateway_binding##*:}"
  [ -n "$gateway_binding" ] || GATEWAY_URL="http://127.0.0.1:${GATEWAY_PORT:-8080}"
fi
printf '      gateway address: %s\n' "$GATEWAY_URL"

if collector_health="$(stack exec -T prometheus wget -q -O - http://otel-collector:13133/ 2>/dev/null)"; then
  pass "Collector health extension answers: ${collector_health}"
else
  fail "Collector health extension does not answer"
fi

# ------------------------------------------------------------------------------------------------ Redis settings
step "Redis memory settings"
redis_limit="$(redis_cli CONFIG GET maxmemory | tail -n 1)"
redis_policy="$(redis_cli CONFIG GET maxmemory-policy | tail -n 1)"
if [ "$redis_limit" = "83886080" ] && [ "$redis_policy" = "volatile-ttl" ]; then
  pass "Redis keeps at most 80 MB and removes only keys with an expiry"
else
  fail "Redis has maxmemory '$redis_limit' and policy '$redis_policy', expected 83886080 and volatile-ttl"
fi
clear_stored_results

# ------------------------------------------------------------------------------------------------ airports
step "Airport suggestions"
get "/api/v1/airports?query=bog"
if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"iataCode":"BOG"'; then
  pass "200 with BOG"
else
  fail "expected 200 with BOG, got status $STATUS: $BODY"
fi

# ------------------------------------------------------------------------------------------------ happy path
step "Happy path: search through the gateway"
happy_checks() {
  happy_id="$(new_correlation_id)"
  search "$happy_id"
  offers="$(printf '%s' "$BODY" | { grep -o '"offerId":"' || true; } | wc -l | tr -d ' ')"
  if [ "$STATUS" = "200" ] && [ "$offers" = "2" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"' \
    && site_is IGNAV OK false && site_is SERPAPI OK false && site_is SKYROUTE_AIR OK false; then
    pass "200 COMPLETE with two offers and the three sites OK, none from the store (correlation ID $happy_id)"
  else
    fail "expected 200 COMPLETE with two offers and three sites OK, got status $STATUS and $offers offers: $BODY"
  fi
  if [ "$ECHOED_ID" = "$happy_id" ]; then
    pass "gateway echoed the correlation ID"
  else
    fail "gateway echoed '$ECHOED_ID' instead of '$happy_id'"
  fi
  check_summary_is_hidden

  on_request="$(printf '%s' "$BODY" | { grep -o '"bookingLinkOnRequest":true' || true; } | wc -l | tr -d ' ')"
  # The tokens of the stand-in start with "stand-in-".
  if [ "$on_request" = "2" ] && ! printf '%s' "$BODY" | grep -q -i 'bookingToken\|stand-in-'; then
    pass "both offers have a booking link on request, and no token"
  else
    fail "expected two offers with bookingLinkOnRequest and without a token, got $on_request: $BODY"
  fi
}
with_redis happy_checks

step "Only simulated calls"
simulated="$(adapter_calls 'real="false"')"
real="$(adapter_calls 'real="true"')"
if [ "$simulated" -ge 1 ] && [ "$real" = "0" ]; then
  pass "the adapter counted $simulated simulated call(s) and no real one"
else
  fail "expected simulated calls and no real one, the adapter counted $simulated and $real"
fi

# ------------------------------------------------------------------------------------------------ trace
step "Trace in Jaeger by correlation.id (every ${TRACE_POLL_INTERVAL_S} s, at most ${TRACE_POLL_MAX_S} s)"
tags="%7B%22correlation.id%22%3A%22${happy_id}%22%7D"
trace_started=$SECONDS
trace_found=0
while [ $((SECONDS - trace_started)) -le "$TRACE_POLL_MAX_S" ]; do
  traces="$(traces_of "$happy_id")"
  if printf '%s' "$traces" | grep -q '"stringValue": *"api-gateway"' \
    && printf '%s' "$traces" | grep -q '"stringValue": *"search-service"' \
    && printf '%s' "$traces" | grep -q '"stringValue": *"provider-ignav"'; then
    trace_found=1
    break
  fi
  sleep "$TRACE_POLL_INTERVAL_S"
done
if [ "$trace_found" = "1" ]; then
  pass "trace with spans from api-gateway, search-service and provider-ignav after $((SECONDS - trace_started)) s"
  printf '      Open %s/search?service=api-gateway&tags=%s\n' "$JAEGER_URL" "$tags"
else
  fail "no trace with spans from all three services for correlation.id $happy_id within ${TRACE_POLL_MAX_S} s"
fi

# ------------------------------------------------------------------------------------------------ typed text
step "No typed airport text in the traces"
marker="zzmarker"
typed_id="$(new_correlation_id)"
get "/api/v1/airports?query=$marker" "$typed_id"
if [ "$STATUS" = "200" ] && [ "$BODY" = "[]" ]; then
  pass "200 with no airports for '$marker'"
else
  fail "expected 200 with no airports for '$marker', got status $STATUS: $BODY"
fi
# The marker proves something only when every span has arrived: the server and client spans of the gateway, and the
# server span of search-service.
typed_started=$SECONDS
typed_complete=0
while [ $((SECONDS - typed_started)) -le "$TRACE_POLL_MAX_S" ]; do
  traces="$(traces_of "$typed_id")"
  if printf '%s' "$traces" | grep -q '"stringValue": *"api-gateway"' \
    && printf '%s' "$traces" | grep -q '"stringValue": *"search-service"' \
    && [ "$(spans_of_kind "$traces" 2)" -ge 2 ] && [ "$(spans_of_kind "$traces" 3)" -ge 1 ]; then
    typed_complete=1
    break
  fi
  sleep "$TRACE_POLL_INTERVAL_S"
done
if [ "$typed_complete" != "1" ]; then
  fail "the trace of correlation.id $typed_id is not complete within ${TRACE_POLL_MAX_S} s"
elif printf '%s' "$traces" | grep -q "$marker"; then
  fail "the typed text '$marker' is in the trace of correlation.id $typed_id"
else
  pass "the trace is complete after $((SECONDS - typed_started)) s and does not hold the typed text"
fi

# ------------------------------------------------------------------------------------------------ three sites
step "Comparison of the three sites: Bogota to Barcelona"
compare_checks() {
  compare_id="$(new_correlation_id)"
  search "$compare_id" 30 BCN
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"' \
    && site_is IGNAV OK false && site_is SERPAPI OK false && site_is SKYROUTE_AIR OK false \
    && [ "$(count_in_body '"itineraryKey":')" = "4" ] && [ "$(count_in_body '"alsoAvailableAt":\[')" = "1" ]; then
    pass "200 COMPLETE: five offers of three sites on four cards, one card with another site"
  else
    fail "expected 200 COMPLETE with four cards of three sites, one with another site, got status $STATUS: $BODY"
  fi
  if printf '%s' "$BODY" | grep -q '"tags":{"best":"[^"]*","cheapest":"[^"]*","fastest":"[^"]*"}'; then
    pass "the best, the cheapest and the fastest offer are tagged"
  else
    fail "expected the three tags, got: $BODY"
  fi
  air_offer_id="$(printf '%s' "$BODY" | sed -n -E 's/.*"offerId":"([^"]*)","provider":"SKYROUTE_AIR".*/\1/p')"

  search "$(new_correlation_id)" 30 BCN
  if [ "$STATUS" = "200" ] && site_is IGNAV OK true && site_is SERPAPI OK true && site_is SKYROUTE_AIR OK false; then
    pass "again: Ignav and SerpApi from the store, SkyRoute Air asked again"
  else
    fail "expected Ignav and SerpApi from the store and SkyRoute Air not, got status $STATUS: $BODY"
  fi

  get "/api/v1/offers/${air_offer_id}?currency=USD&adults=1"
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"provider":"SKYROUTE_AIR"'; then
    pass "200 with the live details of the SkyRoute Air offer"
  else
    fail "expected 200 with the details of the SkyRoute Air offer, got status $STATUS: $BODY"
  fi
}
with_redis compare_checks

compare_started=$SECONDS
compare_complete=0
while [ $((SECONDS - compare_started)) -le "$TRACE_POLL_MAX_S" ]; do
  traces="$(traces_of "$compare_id")"
  missing_spans=""
  for site in IGNAV SERPAPI SKYROUTE_AIR; do
    for span in provider.search provider.call; do
      has_site_span "$traces" "$span" "$site" || missing_spans="$missing_spans $site:$span"
    done
  done
  if [ -z "$missing_spans" ]; then
    compare_complete=1
    break
  fi
  sleep "$TRACE_POLL_INTERVAL_S"
done
if [ "$compare_complete" = "1" ]; then
  pass "the trace has a span for each site and for its call after $((SECONDS - compare_started)) s"
else
  fail "spans missing for correlation.id $compare_id after ${TRACE_POLL_MAX_S} s:$missing_spans"
fi

# ------------------------------------------------------------------------------------------------ stored results
step "The same search from the store, and its offer details"
stored_checks() {
  search "$(new_correlation_id)"
  if [ "$STATUS" = "200" ] && site_is IGNAV OK true && site_is SERPAPI OK true; then
    pass "200 from the store"
  else
    fail "expected 200 with Ignav and SerpApi from the store, got status $STATUS: $BODY"
  fi
  offer_ids="$(printf '%s' "$BODY" | grep -o '"offerId":"[^"]*"' | cut -d'"' -f4 || true)"
  offer_id="$(printf '%s\n' "$offer_ids" | sed -n 1p)"
  second_offer_id="$(printf '%s\n' "$offer_ids" | sed -n 2p)"
  get "/api/v1/offers/${offer_id}?currency=EUR&adults=1"
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"approximatePrice":true'; then
    pass "200 with the offer details in EUR"
  else
    fail "expected 200 with the offer details, got status $STATUS: $BODY"
  fi
}
with_redis stored_checks

# ------------------------------------------------------------------------------------------------ round trip
step "Round trip, asked and then from the store"
round_trip_checks() {
  search "$(new_correlation_id)" 30 MAD 37
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"' && site_is IGNAV OK false; then
    pass "200 COMPLETE with Ignav asked"
  else
    fail "expected 200 COMPLETE with Ignav asked, got status $STATUS: $BODY"
  fi
  search "$(new_correlation_id)" 30 MAD 37
  if [ "$STATUS" = "200" ] && site_is IGNAV OK true && site_is SERPAPI OK true; then
    pass "200 from the store"
  else
    fail "expected 200 with Ignav and SerpApi from the store, got status $STATUS: $BODY"
  fi
}
with_redis round_trip_checks

# ------------------------------------------------------------------------------------------------ booking links
step "Booking links on request"
booking_link_checks() {
  calls_before="$(adapter_calls 'operation="booking_link"')"
  press "$offer_id"
  first_link="$BODY"
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"available":true,"bookingLink":"https://'; then
    pass "200 with an https link"
  else
    fail "expected 200 with an https link, got status $STATUS: $BODY"
  fi
  press "$offer_id"
  calls_after="$(adapter_calls 'operation="booking_link"')"
  if [ "$STATUS" = "200" ] && [ "$BODY" = "$first_link" ] && [ $((calls_after - calls_before)) = "1" ]; then
    pass "the second press gives the same link, and both made one call"
  else
    fail "expected the same link and one call, got status $STATUS and $((calls_after - calls_before)) call(s): $BODY"
  fi
  press "$second_offer_id"
  if [ "$STATUS" = "200" ] && [ "$BODY" = '{"available":false}' ]; then
    pass "200 without a link for the offer that has no suitable one"
  else
    fail "expected 200 with available false, got status $STATUS: $BODY"
  fi
}
with_redis booking_link_checks

# ------------------------------------------------------------------------------------------------ dashboard
step "Every query of the dashboard Search across providers (at most ${METRICS_MAX_S} s for two readings of Prometheus)"
# The time ranges that Grafana fills in are the last 10 minutes here, which hold the searches above.
pending="$(dashboard_queries | sed -E 's/\$__(range|rate_interval)/10m/g')"
query_count="$(printf '%s\n' "$pending" | grep -c . || true)"
if [ "$query_count" = "0" ] || [ "$query_count" != "$(grep -c '"expr"' "$DASHBOARD")" ]; then
  fail "read $query_count queries from $DASHBOARD, which has another number"
fi
metrics_started=$SECONDS
queries_with_data=0
while true; do
  without_data=""
  must_have_data=0
  while IFS=$'\t' read -r panel query; do
    [ -n "$panel" ] || continue
    answer="$(curl -sS --max-time 10 -G "$PROMETHEUS_URL/api/v1/query" --data-urlencode "query=$query" || true)"
    case "$answer" in
      *'"status":"error"'*) fail "$panel: Prometheus refuses the query: $answer" ;;
      *'"status":"success"'*'"result":[]'* | *'"NaN"'* | '')
        without_data="$without_data$panel"$'\t'"$query"$'\n'
        [ -n "$(why_no_data "$panel")" ] || must_have_data=$((must_have_data + 1))
        ;;
      *'"status":"success"'*) queries_with_data=$((queries_with_data + 1)) ;;
      *) fail "$panel: Prometheus answered something else: $answer" ;;
    esac
  done <<<"$pending"
  pending="$without_data"
  if [ "$must_have_data" = "0" ] || [ $((SECONDS - metrics_started)) -ge "$METRICS_MAX_S" ]; then break; fi
  sleep 5
done
pass "$queries_with_data of $query_count queries have data after $((SECONDS - metrics_started)) s"
while IFS=$'\t' read -r panel query; do
  [ -n "$panel" ] || continue
  reason="$(why_no_data "$panel")"
  if [ -n "$reason" ]; then
    printf '      no data, as expected: %s (%s)\n' "$panel" "$reason"
  else
    fail "$panel has no data: $query"
  fi
done <<<"$pending"

# ------------------------------------------------------------------------------------------------ Redis restart
step "Redis restart: counters stay and searches come back within ${REDIS_RECOVERY_S} s"
redis_cli HSET quota:VERIFY lifetime 417 >/dev/null
sleep 2
core restart redis >/dev/null
wait_healthy core "$SECONDS" "$CORE_BUDGET_S" "Redis restarted; core" || true
redis_healthy=$SECONDS
counter="$(redis_cli HGET quota:VERIFY lifetime)"
redis_cli DEL quota:VERIFY >/dev/null
if [ "$counter" = "417" ]; then
  pass "the counter survived the restart"
else
  fail "the counter was 417 before the restart and '$counter' after it"
fi
# A 200 is not enough: SkyRoute Air answers without Redis, the other two do not.
while true; do
  search "$(new_correlation_id)" 31
  [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"' && break
  [ $((SECONDS - redis_healthy)) -ge "$REDIS_RECOVERY_S" ] && break
  sleep 1
done
if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"'; then
  pass "200 COMPLETE again $((SECONDS - redis_healthy)) s after Redis was healthy"
else
  fail "expected 200 COMPLETE within ${REDIS_RECOVERY_S} s, got status $STATUS: $BODY"
fi

# ------------------------------------------------------------------------------------------------ failure path
step "One site stopped: a search that is not stored has the offers of the others"
stack stop provider-ignav >/dev/null
one_site_stopped_checks() {
  search "$(new_correlation_id)" 32 BCN
  if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"status":"PARTIAL"' && site_is IGNAV ERROR false \
    && site_is SERPAPI OK false && site_is SKYROUTE_AIR OK false; then
    pass "200 PARTIAL with Ignav ERROR and the other two OK"
  else
    fail "expected 200 PARTIAL with only Ignav ERROR, got status $STATUS: $BODY"
  fi
}
with_redis one_site_stopped_checks

step "Every site stopped (the 503 is the expected answer)"
stack stop serpapi-wiremock skyroute-air-wiremock >/dev/null
failure_id="$(new_correlation_id)"
search "$failure_id" 33
if [ "$STATUS" = "503" ] && printf '%s' "$BODY" | grep -q '/problems/no-provider-available'; then
  pass "503 /problems/no-provider-available"
else
  fail "expected 503 /problems/no-provider-available, got status $STATUS: $BODY"
fi
if [ "$ECHOED_ID" = "$failure_id" ]; then
  pass "correlation ID echoed on the failure answer"
else
  fail "failure answer echoed '$ECHOED_ID' instead of '$failure_id'"
fi
check_summary_is_hidden
known_link_checks() {
  press "$offer_id"
  if [ "$STATUS" = "200" ] && [ "$BODY" = "$first_link" ]; then
    pass "a link that is known still answers 200"
  else
    fail "expected the known link with every site stopped, got status $STATUS: $BODY"
  fi
}
with_redis known_link_checks
stack start provider-ignav serpapi-wiremock skyroute-air-wiremock >/dev/null
# The failed calls of this step stay in the circuits of the service; a restart forgets them, so that the next search
# or the next run of this script does not find a circuit open.
stack restart search-service >/dev/null
wait_healthy stack "$SECONDS" "$CORE_BUDGET_S" "every site started again; the stack is" || true

# ------------------------------------------------------------------------------------------------ memory use
step "Container memory use"
docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}'

printf '\n'
if [ "$STARTED_AGAIN" -gt 0 ]; then
  printf 'verify.sh: checks started again %d time(s) because Redis was too slow for the service\n' "$STARTED_AGAIN"
fi
if [ "$FAILURES" -gt 0 ]; then
  printf 'verify.sh: %d check(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'verify.sh: all checks passed\n'

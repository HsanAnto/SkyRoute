#!/usr/bin/env bash
# End-to-end check of the local Compose stack (Git Bash or Linux).
#
#   bash scripts/verify.sh
#
# Steps: memory limits, start core (healthy within 180 s), start apps and observability (healthy within 5 minutes),
# Redis memory settings, airports, search through the gateway, its trace in Jaeger by correlation ID, the same search
# from the store and its offer details, counters and recovery after a Redis restart, failure path with the adapter
# stopped, container memory use. Exits non-zero on any failure. The stack is left running; tear it down with
#   docker compose -f infra/docker-compose/docker-compose.yml --profile apps --profile observability down
#
# In Redis it deletes only the stored results (keys that start with search:) and its own hash quota:VERIFY. The quota
# counters of the providers are not touched.
#
# Environment: VERIFY_SKIP_PREPARE=1 skips building and pulling images before the timed start (CI does both in
# earlier steps). GATEWAY_URL and JAEGER_URL override the published addresses. Without GATEWAY_URL the gateway
# address uses the host port Compose actually published (GATEWAY_PORT from the shell or infra/docker-compose/.env,
# default 8080), read with `docker compose port` once the stack is up.
set -euo pipefail

cd "$(dirname "$0")/.."

COMPOSE_FILE="infra/docker-compose/docker-compose.yml"
GATEWAY_URL="${GATEWAY_URL:-}"
JAEGER_URL="${JAEGER_URL:-http://127.0.0.1:16686}"
MEMORY_CEILING_MB=8192
CORE_BUDGET_S=180
APPS_BUDGET_S=300
TRACE_POLL_INTERVAL_S=2
TRACE_POLL_MAX_S=30
REDIS_RECOVERY_S=10

FAILURES=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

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

# Deletes the stored results; an earlier run leaves them in the volume, and they would hide the adapter.
clear_stored_results() {
  redis_cli --scan --pattern 'search:*' | while read -r key; do
    case "$key" in search:*) redis_cli DEL "$key" </dev/null >/dev/null ;; esac
  done
}

# GETs a path of the public API. Sets STATUS and BODY.
get() {
  STATUS="$(curl -sS -o "$WORK_DIR/body" -w '%{http_code}' --max-time 10 "$GATEWAY_URL$1" || true)"
  BODY="$(cat "$WORK_DIR/body" 2>/dev/null || true)"
}

# POSTs a search BOG to MAD with the given correlation ID, the given number of days ahead (30 when absent). Sets
# STATUS, BODY and ECHOED_ID.
search() {
  local correlation_id="$1" departure
  departure="$(date -u -d "+${2:-30} days" +%F)"
  STATUS="$(curl -sS -o "$WORK_DIR/body" -D "$WORK_DIR/headers" -w '%{http_code}' --max-time 10 \
    -H 'Content-Type: application/json' -H "X-Correlation-Id: $correlation_id" \
    --data "{\"origin\":\"BOG\",\"destination\":\"MAD\",\"departureDate\":\"$departure\",\"passengers\":{\"adults\":1},\"cabin\":\"ECONOMY\",\"currency\":\"USD\"}" \
    "$GATEWAY_URL/api/v1/searches" || true)"
  BODY="$(cat "$WORK_DIR/body" 2>/dev/null || true)"
  ECHOED_ID="$(grep -i '^x-correlation-id:' "$WORK_DIR/headers" 2>/dev/null | head -n 1 | cut -d: -f2- | tr -d ' \r' || true)"
}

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
      printf "      %-16s %6d MB\n", s, limit[s] / 1048576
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
happy_id="$(new_correlation_id)"
search "$happy_id"
offers="$(printf '%s' "$BODY" | { grep -o '"offerId":"' || true; } | wc -l | tr -d ' ')"
if [ "$STATUS" = "200" ] && [ "$offers" = "2" ] && printf '%s' "$BODY" | grep -q '"status":"COMPLETE"' \
  && printf '%s' "$BODY" | grep -q '"provider":"IGNAV"' && printf '%s' "$BODY" | grep -q '"fromCache":false'; then
  pass "200 with two offers of IGNAV, not from the store (correlation ID $happy_id)"
else
  fail "expected 200 with two offers of IGNAV and fromCache false, got status $STATUS and $offers offers: $BODY"
fi
if [ "$ECHOED_ID" = "$happy_id" ]; then
  pass "gateway echoed the correlation ID"
else
  fail "gateway echoed '$ECHOED_ID' instead of '$happy_id'"
fi

# ------------------------------------------------------------------------------------------------ trace
step "Trace in Jaeger by correlation.id (every ${TRACE_POLL_INTERVAL_S} s, at most ${TRACE_POLL_MAX_S} s)"
tags="%7B%22correlation.id%22%3A%22${happy_id}%22%7D"
trace_started=$SECONDS
trace_found=0
while [ $((SECONDS - trace_started)) -le "$TRACE_POLL_MAX_S" ]; do
  # Jaeger v2 serves only the api_v3 query API (OTLP JSON); service names are resource attributes.
  traces="$(curl -sS --max-time 5 -G "$JAEGER_URL/api/v3/traces" \
    --data-urlencode "query.service_name=api-gateway" \
    --data-urlencode "query.attributes={\"correlation.id\":\"${happy_id}\"}" \
    --data-urlencode "query.start_time_min=$(date -u -d '-10 minutes' +%Y-%m-%dT%H:%M:%SZ)" \
    --data-urlencode "query.start_time_max=$(date -u -d '+1 minute' +%Y-%m-%dT%H:%M:%SZ)" \
    --data-urlencode "query.search_depth=5" || true)"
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

# ------------------------------------------------------------------------------------------------ stored results
step "The same search from the store, and its offer details"
search "$(new_correlation_id)"
if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"fromCache":true'; then
  pass "200 from the store"
else
  fail "expected 200 with fromCache true, got status $STATUS: $BODY"
fi
offer_id="$(printf '%s' "$BODY" | grep -o '"offerId":"[^"]*"' | head -n 1 | cut -d'"' -f4 || true)"
get "/api/v1/offers/${offer_id}?currency=EUR&adults=1"
if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"approximatePrice":true'; then
  pass "200 with the offer details in EUR"
else
  fail "expected 200 with the offer details, got status $STATUS: $BODY"
fi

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
while true; do
  search "$(new_correlation_id)" 31
  [ "$STATUS" = "200" ] && break
  [ $((SECONDS - redis_healthy)) -ge "$REDIS_RECOVERY_S" ] && break
  sleep 1
done
if [ "$STATUS" = "200" ] && printf '%s' "$BODY" | grep -q '"fromCache":false'; then
  pass "200 again $((SECONDS - redis_healthy)) s after Redis was healthy"
else
  fail "expected 200 with fromCache false within ${REDIS_RECOVERY_S} s, got status $STATUS: $BODY"
fi

# ------------------------------------------------------------------------------------------------ failure path
step "Failure path: adapter stopped, a search that is not stored (the 503 is the expected answer)"
stack stop provider-ignav >/dev/null
failure_id="$(new_correlation_id)"
search "$failure_id" 32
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
stack start provider-ignav >/dev/null
wait_healthy stack "$SECONDS" "$CORE_BUDGET_S" "adapter started again; the stack is" || true

# ------------------------------------------------------------------------------------------------ memory use
step "Container memory use"
docker stats --no-stream --format 'table {{.Name}}\t{{.MemUsage}}\t{{.MemPerc}}'

printf '\n'
if [ "$FAILURES" -gt 0 ]; then
  printf 'verify.sh: %d check(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'verify.sh: all checks passed\n'

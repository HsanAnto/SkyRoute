#!/usr/bin/env bash
# Local latency measurements through the gateway (NFR2.1 to NFR2.3, NFR16.3): cached search, airport suggestions and
# offer details, 100 calls each, and 20 different searches at once whose provider answers after 1.5 s. Prints p50, p95
# and the failures, and exits non-zero when a target is missed. Needs the stack started with the apps profile.
#
#   bash scripts/measure-search.sh            # 100 calls of each kind
#   bash scripts/measure-search.sh 20         # another number of calls
#
# The 20 searches need 20 free calls in the daily cap of 30. The local adapter makes simulated calls, which are given
# back; with real calls enabled, raise the cap first: IGNAV_DAILY_CAP=60 docker compose ... up -d search-service.
#
# It deletes the stored results (keys that start with search:) before it starts, never a counter.
#
# The gateway address is GATEWAY_URL when set, otherwise the host port Compose published for api-gateway
# (GATEWAY_PORT, default 8080).
set -euo pipefail

cd "$(dirname "$0")/.."

COMPOSE_FILE="infra/docker-compose/docker-compose.yml"
CALLS="${1:-100}"
AT_ONCE=20
FAILURES=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

stack() { docker compose -f "$COMPOSE_FILE" --profile apps "$@"; }
redis_cli() { stack exec -T redis redis-cli "$@" | tr -d '\r'; }

if [ -z "${GATEWAY_URL:-}" ]; then
  gateway_binding="$(stack port api-gateway 8080 || true)"
  if [ -n "$gateway_binding" ]; then
    GATEWAY_URL="http://127.0.0.1:${gateway_binding##*:}"
  else
    GATEWAY_URL="http://127.0.0.1:${GATEWAY_PORT:-8080}"
  fi
fi

search_body() { # destination, days ahead
  printf '{"origin":"BOG","destination":"%s","departureDate":"%s","passengers":{"adults":1},"cabin":"ECONOMY","currency":"USD"}' \
    "$1" "$(date -u -d "+$2 days" +%F)"
}

# One call; prints its status and time.
post() {
  curl -sS -o /dev/null -w '%{http_code} %{time_total}\n' --max-time 10 \
    -H 'Content-Type: application/json' --data "$1" "$GATEWAY_URL/api/v1/searches" || printf '000 10\n'
}
fetch() {
  curl -sS -o /dev/null -w '%{http_code} %{time_total}\n' --max-time 10 "$GATEWAY_URL$1" || printf '000 10\n'
}

# Reads "status seconds" lines; prints the figures and counts a miss when the figure is not under the target.
report() { # label, target in ms, figure the target is for: p95 or max
  local results errors figures reached
  results="$(cat)"
  errors="$(printf '%s\n' "$results" | awk '$1 != "200" { e++ } END { print e + 0 }')"
  # Nearest-rank percentiles over the sorted durations (portable awk, no gawk extensions).
  figures="$(printf '%s\n' "$results" | awk '{ printf "%.3f\n", $2 * 1000 }' | sort -n | awk '
    { times[NR] = $1 }
    END {
      i50 = int((NR * 50 + 99) / 100); i95 = int((NR * 95 + 99) / 100)
      printf "%d %.0f %.0f %.0f", NR, times[i50], times[i95], times[NR]
    }')"
  # shellcheck disable=SC2086 # four numbers
  set -- "$1" "$2" "$3" $figures
  if [ "$3" = "max" ]; then reached="$7"; else reached="$6"; fi
  printf '%-20s calls: %3d  failures: %d  p50: %4d ms  p95: %4d ms  max: %4d ms  target: %s < %d ms' \
    "$1" "$4" "$errors" "$5" "$6" "$7" "$3" "$2"
  if [ "$errors" -gt 0 ] || [ "$reached" -ge "$2" ]; then
    printf '  MISSED\n'
    FAILURES=$((FAILURES + 1))
  else
    printf '\n'
  fi
}

redis_cli --scan --pattern 'search:*' | while read -r key; do
  case "$key" in search:*) redis_cli DEL "$key" </dev/null >/dev/null ;; esac
done

cached="$(search_body MAD 30)"
offer_id="$(curl -sS --max-time 10 -H 'Content-Type: application/json' --data "$cached" "$GATEWAY_URL/api/v1/searches" \
  | grep -o '"offerId":"[^"]*"' | head -n 1 | cut -d'"' -f4 || true)"
if [ -z "$offer_id" ]; then
  printf 'measure-search.sh: the first search gave no offer; is the stack up?\n' >&2
  exit 1
fi

repeat() { local i; for ((i = 0; i < CALLS; i++)); do "$@"; done; }

repeat post "$cached" >"$WORK_DIR/cached"
report "cached search" 300 p95 <"$WORK_DIR/cached"
letters=(a b c d e f g h i j k l m n o p q r s t u v w x y z)
for ((i = 0; i < CALLS; i++)); do
  fetch "/api/v1/airports?query=${letters[$((i % 26))]}${letters[$((i / 26 % 26))]}"
done >"$WORK_DIR/airports"
report "airports" 200 p95 <"$WORK_DIR/airports"
repeat fetch "/api/v1/offers/${offer_id}?currency=EUR&adults=1" >"$WORK_DIR/offers"
report "offer details" 200 p95 <"$WORK_DIR/offers"

bodies=()
for ((i = 0; i < AT_ONCE; i++)); do bodies+=("$(search_body SCL $((40 + i)))"); done
for ((i = 0; i < AT_ONCE; i++)); do post "${bodies[$i]}" >"$WORK_DIR/at-once-$i" & done
wait
cat "$WORK_DIR"/at-once-* >"$WORK_DIR/at-once"
report "$AT_ONCE searches at once" 3800 max <"$WORK_DIR/at-once"
if awk '$2 < 1.5 { fast++ } END { exit fast ? 0 : 1 }' "$WORK_DIR/at-once"; then
  printf 'The provider did not wait 1.5 s: WireMock runs with older mappings. Restart it and measure again:\n' >&2
  printf '  docker compose -f %s --profile apps restart ignav-wiremock\n' "$COMPOSE_FILE" >&2
  FAILURES=$((FAILURES + 1))
fi

if [ "$FAILURES" -gt 0 ]; then
  printf 'measure-search.sh: %d measurement(s) missed\n' "$FAILURES" >&2
  exit 1
fi

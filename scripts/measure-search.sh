#!/usr/bin/env bash
# Local latency measurement of the stub search (informative, NFR16.1): one warm-up call, then 100 sequential
# searches through the gateway; prints p50 and p95 in milliseconds. Needs the stack started with the apps profile.
#
#   bash scripts/measure-search.sh            # 100 calls
#   bash scripts/measure-search.sh 20         # another number of calls
#
# The gateway address is GATEWAY_URL when set, otherwise the host port Compose published for api-gateway
# (GATEWAY_PORT, default 8080).
set -euo pipefail

cd "$(dirname "$0")/.."

if [ -z "${GATEWAY_URL:-}" ]; then
  gateway_binding="$(docker compose -f infra/docker-compose/docker-compose.yml --profile apps port api-gateway 8080 || true)"
  if [ -n "$gateway_binding" ]; then
    GATEWAY_URL="http://127.0.0.1:${gateway_binding##*:}"
  else
    GATEWAY_URL="http://127.0.0.1:${GATEWAY_PORT:-8080}"
  fi
fi
CALLS="${1:-100}"
DEPARTURE="$(date -u -d '+30 days' +%F)"
BODY="{\"origin\":\"BOG\",\"destination\":\"MAD\",\"departureDate\":\"$DEPARTURE\",\"passengers\":{\"adults\":1},\"cabin\":\"ECONOMY\",\"currency\":\"USD\"}"

call() {
  curl -sS -o /dev/null -w '%{http_code} %{time_total}\n' --max-time 10 \
    -H 'Content-Type: application/json' --data "$BODY" "$GATEWAY_URL/api/v1/searches" || printf '000 10\n'
}

call >/dev/null

results="$(for _ in $(seq 1 "$CALLS"); do call; done)"

errors="$(printf '%s\n' "$results" | awk '$1 != "200" { e++ } END { print e + 0 }')"
# Nearest-rank percentiles over the sorted durations (portable awk, no gawk extensions).
printf '%s\n' "$results" | awk '{ printf "%.3f\n", $2 * 1000 }' | sort -n | awk -v calls="$CALLS" -v errors="$errors" '
  { times[NR] = $1 }
  END {
    n = NR
    i50 = int((n * 50 + 99) / 100); if (i50 < 1) i50 = 1
    i95 = int((n * 95 + 99) / 100); if (i95 < 1) i95 = 1
    printf "calls: %d, non-200 answers: %d\n", calls, errors
    printf "p50: %.0f ms\np95: %.0f ms\n", times[i50], times[i95]
  }'

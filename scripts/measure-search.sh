#!/usr/bin/env bash
# Local latency and memory measurements through the gateway. Prints p50, p95 and the failures, and exits non-zero when a
# target is missed. Needs the stack started with the apps profile.
#
#   - Cached search, airport suggestions, offer details and a known booking link, 100 calls each.
#   - 20 different searches at once whose provider answers after 1.5 s.
#   - Cached search and offer details of a result with 200 offers and long identifiers, 100 calls each, and the time the
#     adapter needs for 20 such answers.
#   - 20 searches at once whose provider answers with almost 5 MB: no out-of-memory error, no restart, and at least 15
#     answered. The rest may reach their time limit on a slow computer.
#
# The provider is Ignav. The other two sites are asked as well, so a search counts as answered only when Ignav is OK in it.
#
#   bash scripts/measure-search.sh            # 100 calls of each kind
#   bash scripts/measure-search.sh 20         # another number of calls
#
# It stops before anything else when real Ignav calls are on, or when it cannot tell (scripts/require-stand-in.sh). All
# its calls are simulated and are given back to the counters; at most 20 of the daily cap of 30 are taken at once.
#
# It deletes the stored results and links (keys that start with search:) before it starts, never a counter. The answer
# of almost 5 MB is a stub that it adds to the running stand-in and removes when it ends, also after an error.
#
# The gateway address is GATEWAY_URL when set, otherwise the host port Compose published for api-gateway
# (GATEWAY_PORT, default 8080).
set -euo pipefail

cd "$(dirname "$0")/.."

# shellcheck source=scripts/require-stand-in.sh
. scripts/require-stand-in.sh
require_stand_in || exit 1

COMPOSE_FILE="infra/docker-compose/docker-compose.yml"
CALLS="${1:-100}"
AT_ONCE=20
ANSWERED_AT_LEAST=15
LARGE_STUB_ID="5b1f0c5e-0a3d-4d0e-9c55-000000000005"
LARGE_ANSWER_BYTES=5200000 # the adapter reads at most 5,242,880
FAILURES=0
WORK_DIR="$(mktemp -d)"

stack() { docker compose -f "$COMPOSE_FILE" --profile apps "$@"; }

# Calls WireMock's admin address from inside its container, because no port is published. Reads the body from stdin.
# Git Bash must not turn /__admin into a Windows path.
stand_in_admin() { # method, path
  MSYS_NO_PATHCONV=1 stack exec -T ignav-wiremock \
    curl -sS -f -o /dev/null -X "$1" -H 'Content-Type: application/json' --data-binary @- "http://127.0.0.1:8080$2"
}

LARGE_STUB_ADDED=0
clean_up() {
  rm -rf "$WORK_DIR"
  if [ "$LARGE_STUB_ADDED" = "1" ]; then
    stand_in_admin DELETE "/__admin/mappings/$LARGE_STUB_ID" </dev/null \
      || printf 'The stub of 5 MB was not removed; restart ignav-wiremock to remove it.\n' >&2
  fi
}
trap clean_up EXIT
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

# One search; prints its status and time. With three sites a 200 alone does not say that Ignav answered, so a 200
# without Ignav OK is printed as "partial" and counts as a failure.
post() {
  local answer="$WORK_DIR/answer-$BASHPID" result
  result="$(curl -sS -o "$answer" -w '%{http_code} %{time_total}' --max-time 15 \
    -H 'Content-Type: application/json' --data "$1" "$GATEWAY_URL/api/v1/searches" || printf '000 15')"
  if [ "${result%% *}" = "200" ] && ! grep -q '"provider":"IGNAV","status":"OK"' "$answer"; then
    result="partial ${result#* }"
  fi
  printf '%s\n' "$result"
}
press() {
  curl -sS -o /dev/null -w '%{http_code} %{time_total}\n' --max-time 15 -X POST \
    "$GATEWAY_URL/api/v1/offers/$1/booking-link" || printf '000 15\n'
}
fetch() {
  curl -sS -o /dev/null -w '%{http_code} %{time_total}\n' --max-time 15 "$GATEWAY_URL$1" || printf '000 15\n'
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
  printf '%-26s calls: %3d  failures: %d  p50: %4d ms  p95: %4d ms  max: %4d ms  target: %s < %d ms' \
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

# Searches and prints the offer IDs, one per line.
offer_ids() {
  curl -sS --max-time 15 -H 'Content-Type: application/json' --data "$1" "$GATEWAY_URL/api/v1/searches" \
    | grep -o '"offerId":"[^"]*"' | cut -d'"' -f4 || true
}

# The searches the adapter has answered since it started, by time: "upper bound in seconds, number up to it".
adapter_times() {
  stack exec -T provider-ignav bash -c \
    'exec 3<>/dev/tcp/127.0.0.1/9091 && printf "GET /actuator/prometheus HTTP/1.0\r\n\r\n" >&3 && cat <&3' </dev/null \
    | tr -d '\r' | awk '
      /^http_server_requests_seconds_bucket\{/ && index($0, "uri=\"/internal/v1/offers/search\"") {
        match($0, /le="[^"]*"/)
        count[substr($0, RSTART + 4, RLENGTH - 5)] += $NF
      }
      END { for (le in count) print le, count[le] }'
}

# Name, restarts, start time and out-of-memory mark of the containers that handle the large answers.
containers() {
  # shellcheck disable=SC2046 # one argument per container
  docker inspect --format '{{.Name}} {{.RestartCount}} {{.State.StartedAt}} {{.State.OOMKilled}}' \
    $(stack ps -q provider-ignav search-service ignav-wiremock serpapi-wiremock skyroute-air-wiremock)
}

cached="$(search_body MAD 30)"
offer_id="$(offer_ids "$cached" | sed -n 1p)"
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
press "$offer_id" >/dev/null
repeat press "$offer_id" >"$WORK_DIR/links"
report "known booking link" 200 p95 <"$WORK_DIR/links"

bodies=()
for ((i = 0; i < AT_ONCE; i++)); do bodies+=("$(search_body SCL $((40 + i)))"); done
for ((i = 0; i < AT_ONCE; i++)); do post "${bodies[$i]}" >"$WORK_DIR/at-once-$i" & done
wait
cat "$WORK_DIR"/at-once-* >"$WORK_DIR/at-once"
report "$AT_ONCE searches at once" 5000 max <"$WORK_DIR/at-once"
if awk '$2 < 1.5 { fast++ } END { exit fast ? 0 : 1 }' "$WORK_DIR/at-once"; then
  printf 'The provider did not wait 1.5 s: WireMock runs with older mappings. Restart it and measure again:\n' >&2
  printf '  docker compose -f %s --profile apps restart ignav-wiremock\n' "$COMPOSE_FILE" >&2
  FAILURES=$((FAILURES + 1))
fi

# ---- a result with 200 offers and identifiers of 2,000 characters
large="$(search_body GRU 30)"
large_ids="$(offer_ids "$large")"
large_count="$(printf '%s\n' "$large_ids" | grep -c . || true)"
if [ "$large_count" != "200" ]; then
  printf 'The large result has %s offers instead of 200\n' "$large_count" >&2
  FAILURES=$((FAILURES + 1))
fi
repeat post "$large" >"$WORK_DIR/large"
report "cached search, 200 offers" 300 p95 <"$WORK_DIR/large"
repeat fetch "/api/v1/offers/$(printf '%s\n' "$large_ids" | sed -n '$p')?currency=EUR&adults=1" >"$WORK_DIR/large-offers"
report "offer details, 200 offers" 200 p95 <"$WORK_DIR/large-offers"

# The time of the stand-in is included, so the work of the adapter alone takes less.
adapter_times | sort >"$WORK_DIR/times-before"
for ((i = 0; i < 20; i++)); do post "$(search_body GRU $((40 + i)))"; done >"$WORK_DIR/adapter"
adapter_times | sort >"$WORK_DIR/times-after"
# The 95th percentile of 20 is the 19th: it is under 100 ms when at least 19 are in the buckets up to 0.1 s.
adapter_p95="$(awk '
  NR == FNR { before[$1] = $2; next }
  $1 != "+Inf" { print $1, $2 - before[$1] }' "$WORK_DIR/times-before" "$WORK_DIR/times-after" \
  | sort -g | awk '$2 >= 19 { printf "%.0f", $1 * 1000; exit }')"
answered="$(awk '$1 == "200" { n++ } END { print n + 0 }' "$WORK_DIR/adapter")"
printf '%-26s calls:  20  failures: %d  p95: at most %s ms  target: p95 < 100 ms' \
  "adapter, 200 offers" $((20 - answered)) "${adapter_p95:-?}"
if [ "$answered" != "20" ] || [ -z "$adapter_p95" ] || [ "$adapter_p95" -gt 100 ]; then
  printf '  MISSED\n'
  FAILURES=$((FAILURES + 1))
else
  printf '\n'
fi

# ---- 20 answers of almost 5 MB at once
# One itinerary of the usual size, repeated with another number and price until the answer has the wanted size.
large_stub() {
  perl -e '
    my ($id, $size) = @ARGV;
    my ($start, $end) = (q({"origin":"BOG","destination":"UIO","departure_date":"2027-01-20","itineraries":[),
      q(],"observed_at":"2026-12-22T10:00:00Z"}));
    my ($body, $n) = ($start, 0);
    while (1) {
      my $one = sprintf(q({"ignav_id":"stand-in-large-%d","cabin_class":"economy","has_mixed_carriers":false,) .
        q("price":{"amount":%d.50,"currency":"USD","status":"verified"},"outbound":{"carrier":"Iberia",) .
        q("duration_minutes":645,"segments":[{"marketing_carrier_code":"IB","marketing_carrier_name":"Iberia",) .
        q("flight_number":"%d","operating_carrier_code":"IB","operating_carrier_name":"Iberia",) .
        q("departure_airport":"BOG","departure_time_local":"2027-01-20T15:35:00","departure_timezone":"America/Bogota",) .
        q("departure_time_utc":"2027-01-20T20:35:00Z","arrival_airport":"UIO","arrival_time_local":) .
        q("2027-01-21T02:20:00","arrival_timezone":"America/Guayaquil","arrival_time_utc":"2027-01-21T07:20:00Z",) .
        q("duration_minutes":645,"aircraft":"A350"}]}}), $n, 1000 + $n, $n);
      last if length($body) + length($one) + 1 + length($end) > $size;
      $body .= ($n ? "," : "") . $one;
      $n++;
    }
    $body .= $end;
    $body =~ s/"/\\"/g;
    print qq({"id":"$id","name":"measure-search.sh: BOG to UIO, almost 5 MB","priority":1,"persistent":false,) .
      qq("request":{"method":"POST","urlPath":"/api/fares/one-way","bodyPatterns":[{"matchesJsonPath":) .
      qq({"expression":"\$.destination","equalTo":"UIO"}}]},"response":{"status":200,"headers":) .
      qq({"Content-Type":"application/json"},"body":"$body"}});
  ' "$LARGE_STUB_ID" "$LARGE_ANSWER_BYTES"
}

containers >"$WORK_DIR/containers-before"
large_started="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
LARGE_STUB_ADDED=1
large_stub | stand_in_admin POST /__admin/mappings
bodies=()
for ((i = 0; i < AT_ONCE; i++)); do bodies+=("$(search_body UIO $((40 + i)))"); done
for ((i = 0; i < AT_ONCE; i++)); do post "${bodies[$i]}" >"$WORK_DIR/five-mb-$i" & done
wait
cat "$WORK_DIR"/five-mb-* >"$WORK_DIR/five-mb"
answered="$(awk '$1 == "200" { n++ } END { print n + 0 }' "$WORK_DIR/five-mb")"
slowest="$(awk '$2 > max { max = $2 } END { printf "%.0f", max * 1000 }' "$WORK_DIR/five-mb")"
containers >"$WORK_DIR/containers-after"
out_of_memory="$(stack logs --no-color --since "$large_started" provider-ignav search-service ignav-wiremock 2>/dev/null \
  | grep -c 'OutOfMemoryError' || true)"
printf '%-26s calls: %3d  answered: %d  max: %d ms  out-of-memory errors: %d  target: at least %d answered, no error' \
  "$AT_ONCE answers of 5 MB" "$AT_ONCE" "$answered" "$slowest" "$out_of_memory" "$ANSWERED_AT_LEAST"
if [ "$answered" -lt "$ANSWERED_AT_LEAST" ] || [ "$out_of_memory" != "0" ]; then
  printf '  MISSED\n'
  FAILURES=$((FAILURES + 1))
else
  printf '\n'
fi
if ! cmp -s "$WORK_DIR/containers-before" "$WORK_DIR/containers-after"; then
  printf 'A container restarted or ran out of memory:\n' >&2
  cat "$WORK_DIR/containers-after" >&2
  FAILURES=$((FAILURES + 1))
fi

if [ "$FAILURES" -gt 0 ]; then
  printf 'measure-search.sh: %d measurement(s) missed\n' "$FAILURES" >&2
  exit 1
fi

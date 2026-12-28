#!/usr/bin/env bash
# The load test of the search with three sites (k6): tests/load/README.md says what each step proves.
#
#   bash scripts/load-test.sh complete   # every step: about 15 minutes, plus building and starting
#   bash scripts/load-test.sh short      # the steps for a pull request: about 3 minutes, plus building and starting
#
# It uses a stack of its own, the Compose project "skyroute-load" with its own network, data and settings file
# (tests/load/load.settings), and removes it at the end, also after an error and after Ctrl+C. Your stack must be stopped
# first, because both use the same ports; the script says so and never stops it. Only "short" on GitHub
# (GITHUB_ACTIONS=true) uses the stack that is already running there.
#
# No real site is called. It stops before the first search when real calls are on or cannot be read, when the adapter has
# a key, or when one of the limited sites has room for fewer than 20 calls. scripts/test-load-test.sh tests this.
#
# Each step is one run of k6 with its own targets. After a step that fails it goes on with the next one and ends with an
# error; when the sites do not answer at all it ends there. Results: tests/load/results/<time>-<complete or short>/.
set -euo pipefail

cd "$(dirname "$0")/.."

# Git Bash would turn the paths inside the containers into Windows paths.
export MSYS_NO_PATHCONV=1

STACK_FILE="infra/docker-compose/docker-compose.yml"
SETTINGS_FILE="tests/load/load.settings"
NORMAL_PROJECT="skyroute"
LOAD_PROJECT="skyroute-load"
ROOM_FOR_CALLS=20
BUILD_LIMIT_S=1800
START_LIMIT_S=300
HEAP_LIMIT_MB=384
LARGE_ANSWER_MIN=1800000
LARGE_ANSWER_MAX=2097152 # search-service refuses a longer answer
IGNAV_ANSWER_MAX=5242880 # the adapter refuses a longer answer
JAEGER_URL="http://127.0.0.1:16686"
SITES=(ignav-wiremock serpapi-wiremock skyroute-air-wiremock)
MEASURED=(api-gateway search-service provider-ignav "${SITES[@]}")

MODE="${1:-}"
case "$MODE" in
  complete | short) ;;
  *)
    printf 'usage: bash scripts/load-test.sh complete|short\n' >&2
    exit 2
    ;;
esac
OWN_STACK=1
if [ "$MODE" = "short" ] && [ "${GITHUB_ACTIONS:-}" = "true" ]; then OWN_STACK=0; fi

step() { printf '\n== %s\n' "$*"; }
pass() { printf 'PASS  %s\n' "$*"; }
fail() {
  printf 'FAIL  %s\n' "$*" >&2
  FAILURES=$((FAILURES + 1))
}
# Ends the script; what it started is removed by clean_up.
stop() {
  printf 'STOPPED  %s\n' "$1" >&2
  exit 1
}

# Compose with a limit in seconds, the first argument.
stack() {
  local limit="$1"
  shift
  timeout --foreground "$limit" docker compose -f "$STACK_FILE" --profile apps --profile observability "$@"
}

FAILURES=0
STARTED=0
AIR_FAILING=0
RESULTS=""
WORK_DIR="$(mktemp -d)"
K6_NAME="$LOAD_PROJECT-k6"

# Safety step 8. A second Ctrl+C must not leave half of it.
clean_up() {
  local code=$?
  trap '' INT TERM
  trap - EXIT
  if [ "$STARTED" = "1" ]; then
    docker rm -f "$K6_NAME" >/dev/null 2>&1 || true
    if [ "$OWN_STACK" = "0" ]; then
      if [ "$AIR_FAILING" = "1" ]; then set_air Started || true; fi
    else
      step "Remove the stack of the load test"
      if remove_own_stack; then
        pass "containers, network and data of $LOAD_PROJECT removed"
      else
        printf 'FAIL  not everything of %s was removed; run the script again to remove it\n' "$LOAD_PROJECT" >&2
        code=1
      fi
      printf 'To start your stack again:\n  docker compose -f %s --profile apps --profile observability up -d\n' "$STACK_FILE"
    fi
  fi
  if [ -n "$RESULTS" ]; then printf 'Results: %s\n' "$RESULTS"; fi
  rm -rf "$WORK_DIR"
  exit "$code"
}
trap clean_up EXIT
trap 'printf "\nInterrupted\n" >&2; exit 130' INT
trap 'exit 143' TERM

remove_own_stack() { stack 180 down --volumes --remove-orphans >"$WORK_DIR/down" 2>&1 || { cat "$WORK_DIR/down" >&2; return 1; }; }

# ------------------------------------------------------------------------------------------------ safety steps 1 to 3
if [ "$OWN_STACK" = "1" ]; then
  step "Your stack is stopped"
  running="$(docker ps --filter "label=com.docker.compose.project=$NORMAL_PROJECT" --format '{{.Names}}')" \
    || stop "Docker does not say which containers are running."
  if [ -n "$running" ]; then
    stop "Your stack is running, and both use the same ports. Nothing was changed. Stop it with
  docker compose -f $STACK_FILE --profile apps --profile observability stop"
  fi
  pass "no container of $NORMAL_PROJECT is running"

  # The variables that docker-compose.yml reads, taken from the file itself, so that a new one cannot be forgotten: a key
  # or another value of this shell must not reach the test. "$$" is a dollar sign for the container, not a variable.
  variables="$(perl -ne 'print "$1\n" while /(?<!\$)\$\{?([A-Za-z_][A-Za-z0-9_]*)/g' "$STACK_FILE" | sort -u)"
  if [ -z "$variables" ]; then stop "No variable was found in $STACK_FILE."; fi
  while IFS= read -r name; do unset "$name"; done <<<"$variables"
  while IFS= read -r name; do if [ -n "$name" ]; then unset "$name"; fi; done <<<"$(compgen -e COMPOSE_ || true)"

  export COMPOSE_PROJECT_NAME="$LOAD_PROJECT"
  export COMPOSE_ENV_FILES="$SETTINGS_FILE"
  export SKYROUTE_NETWORK="$LOAD_PROJECT"
  export IGNAV_REAL_API=false
fi

# ------------------------------------------------------------------------------------------------ safety step 4
step "Real calls are off in the settings"
# shellcheck source=scripts/require-stand-in.sh
. scripts/require-stand-in.sh
require_stand_in || stop "The load test does not start. A stack of its own reads $SETTINGS_FILE and no .env file."

# ------------------------------------------------------------------------------------------------ safety step 5
STARTED=1
if [ "$OWN_STACK" = "1" ]; then
  step "Remove what an interrupted run left"
  docker rm -f "$K6_NAME" >/dev/null 2>&1 || true
  remove_own_stack || stop "What an earlier run left cannot be removed."
  pass "nothing of $LOAD_PROJECT is left"

  step "Build the images from the current code and get k6"
  begin=$SECONDS
  stack "$BUILD_LIMIT_S" build --quiet || stop "The images could not be built."
  stack "$BUILD_LIMIT_S" --profile load pull --quiet --policy missing k6 || stop "The image of k6 could not be downloaded."
  pass "ready after $((SECONDS - begin)) s"

  step "Start the stack of the load test (at most $START_LIMIT_S s)"
  begin=$SECONDS
  stack $((START_LIMIT_S + 60)) up -d --wait --wait-timeout "$START_LIMIT_S" >"$WORK_DIR/up" 2>&1 \
    || { tail -n 20 "$WORK_DIR/up" >&2; stop "The stack of the load test did not become healthy."; }
  pass "healthy after $((SECONDS - begin)) s"
fi

# ------------------------------------------------------------------------------------------------ safety step 6
step "Only stand-ins answer"
adapter="$(stack 30 ps --status running --quiet provider-ignav)" || adapter=""
if [ -z "$adapter" ]; then stop "The Ignav adapter is not running, so it cannot be checked."; fi
require_stand_in || stop "The running adapter is not certain to use the stand-in."
# shellcheck disable=SC2016 # read inside the container; only yes or no comes out, never the value
has_key="$(stack 30 exec -T provider-ignav bash -c 'if [ -n "${IGNAV_API_KEY:-}" ]; then echo yes; else echo no; fi' </dev/null | tr -d '\r')" \
  || has_key=""
if [ "$has_key" != "no" ]; then stop "The Ignav adapter has a key, or it cannot be read. The load test runs without one."; fi
pass "the Ignav adapter has no key"
serpapi="$(stack 30 exec -T search-service printenv PROVIDER_SERPAPI_URL </dev/null | tr -d '\r')" || serpapi=""
if [ "$serpapi" != "http://serpapi-wiremock:8080" ]; then stop "The address of SerpApi is not that of its stand-in."; fi
pass "SerpApi is its stand-in"

# ------------------------------------------------------------------------------------------------ safety step 7
# The measurements of a service, read inside its container because their port is not published.
metrics() { # service, port
  stack 30 exec -T "$1" bash -c \
    "exec 3<>/dev/tcp/127.0.0.1/$2 && printf 'GET /actuator/prometheus HTTP/1.0\r\n\r\n' >&3 && cat <&3" </dev/null | tr -d '\r'
}

# One line for each limit: "free", "few" or "unreadable", the site, the limit, calls used, calls allowed.
allowance() {
  metrics search-service 9081 | awk -v room="$ROOM_FOR_CALLS" '
    function label(name) { match($0, name "=\"[^\"]*\""); return substr($0, RSTART + length(name) + 2, RLENGTH - length(name) - 3) }
    /^skyroute_quota_used\{/ { used[label("provider") " " label("limit")] = $NF }
    /^skyroute_quota_cutoff\{/ { allowed[label("provider") " " label("limit")] = $NF; count[label("provider")]++ }
    END {
      for (key in allowed) {
        if (used[key] !~ /^[0-9.E+]+$/ || allowed[key] !~ /^[0-9.E+]+$/) print "unreadable", key
        else print (allowed[key] - used[key] >= room ? "free" : "few"), key, used[key] + 0, allowed[key] + 0
      }
      if (count["IGNAV"] < 3) print "unreadable IGNAV limits"
      if (count["SERPAPI"] < 3) print "unreadable SERPAPI limits"
    }' | sort
}

step "Room for $ROOM_FOR_CALLS calls at each limit"
# The service reads its counters 3 s after it starts and then every 30 s.
for ((try = 1; ; try++)); do
  limits="$(allowance)" || limits=""
  if [ -n "$limits" ] && ! grep -q '^unreadable' <<<"$limits"; then break; fi
  if [ "$try" -ge 20 ]; then
    stop "The calls already used cannot be read: $(grep '^unreadable' <<<"$limits" | sort -u | tr '\n' ';')"
  fi
  sleep 2
done
while read -r verdict site limit used allowed; do
  if [ "$verdict" = "few" ]; then
    stop "$site has room for only $((allowed - used)) calls at its limit \"$limit\" ($used of $allowed used); the test needs $ROOM_FOR_CALLS."
  fi
  printf '      %-8s %-9s %s of %s used\n' "$site" "$limit" "$used" "$allowed"
done <<<"$limits"
pass "every limit has room"

# ------------------------------------------------------------------------------------------------ results
RESULTS="tests/load/results/$(date -u +%Y%m%d-%H%M%S)-$MODE"
mkdir -p "$RESULTS"
TABLE="$RESULTS/table.md"
GATEWAY_TABLE="$WORK_DIR/gateway.md"
printf 'step,round,number,status,ms,largestLatencyMs,ignav,serpapi,skyrouteAir,correlationId,result\n' >"$RESULTS/searches.csv"
printf 'step,container,startedAgain,endedForLackOfMemory,limitKb,nowKb,highestKb,anonymousKb,fileCacheKb,limitHits,swapNowKb,swapHighestKb,memoryAndSwapHighestKb,processNowKb,processHighestKb,processSwapKb,heapUsedKb,heapReservedKb,nonHeapReservedKb,directBuffersKb,threads,swapKb,ownKb\n' >"$RESULTS/memory.csv"
printf '| Step | Searches | Good | Median | p95 | Longest | Own work, p95 | Target | Result |\n| --- | --- | --- | --- | --- | --- | --- | --- | --- |\n' >"$TABLE"
printf '| Step | Trip | Answered from | Offers | Searches | Average | p95 at most |\n| --- | --- | --- | --- | --- | --- | --- |\n' >"$GATEWAY_TABLE"

# No address belongs in the results (NFR15).
without_addresses() { sed -E 's#https?://[^ ",)]+#[address]#g'; }

# The gateway's own measurement of the search time: one line "trip source answered figure value" for each figure.
gateway_times() {
  metrics api-gateway 9080 | awk '
    function label(name) { return match($0, name "=\"[^\"]*\"") ? substr($0, RSTART + length(name) + 2, RLENGTH - length(name) - 3) : "" }
    /^skyroute_search_time_seconds_(bucket|count|sum)\{/ {
      figure = /_bucket\{/ ? "le=" label("le") : /_count\{/ ? "count" : "sum"
      print label("trip_type"), label("source"), label("answered"), figure, $NF
    }'
}

# What the gateway measured between two readings, as rows of a table. 95% of the searches are under the last figure.
gateway_rows() { # step, reading before, reading after
  awk -v step="$1" '
    { key = $1 " " $2 " " $3 }
    NR == FNR { before[key, $4] = $5; next }
    { value = $5 - before[key, $4] }
    $4 == "count" { count[key] = value }
    $4 == "sum" { sum[key] = value }
    $4 ~ /^le=/ { le = substr($4, 4); if (le != "+Inf") { n[key]++; limit[key, n[key]] = le; reached[key, n[key]] = value } }
    END {
      for (key in count) if (count[key] > 0) {
        best = ""
        for (i = 1; i <= n[key]; i++)
          if (reached[key, i] >= 0.95 * count[key] && (best == "" || limit[key, i] + 0 < best)) best = limit[key, i] + 0
        split(key, part, " ")
        printf "| %s | %s | %s | %s | %d | %d ms | %s |\n", step, part[1], part[2], part[3] == "true" ? "yes" : "no",
          count[key], sum[key] / count[key] * 1000, best == "" ? "over the scale" : best * 1000 " ms"
      }
    }' "$2" "$3"
}

# Keeps what the services know about some searches: their log lines and, from the traces, the times of the gateway,
# search-service, the adapter and the stand-ins. Arguments: file for it, time since, file with correlation IDs.
keep_evidence() {
  local file="$1" since="$2" ids="$3" id
  sleep 3 # the services send their spans every few seconds
  {
    printf '# Log lines\n'
    stack 60 logs --no-color --since "$since" api-gateway search-service provider-ignav "${SITES[@]}" 2>/dev/null \
      | grep -F -f "$ids" | without_addresses || true
    while IFS= read -r id; do
      printf '\n# %s: start, time, service, kind, name\n' "$id"
      curl -sS --max-time 5 -G "$JAEGER_URL/api/v3/traces" \
        --data-urlencode "query.service_name=api-gateway" \
        --data-urlencode "query.attributes={\"correlation.id\":\"$id\"}" \
        --data-urlencode "query.start_time_min=$since" \
        --data-urlencode "query.start_time_max=$(date -u -d '+1 minute' +%Y-%m-%dT%H:%M:%SZ)" \
        --data-urlencode "query.search_depth=5" 2>/dev/null \
        | perl tests/load/span-times.pl | without_addresses || printf 'no trace\n'
    done <"$ids"
  } >"$file" 2>/dev/null
  printf '      log lines and times of these searches: %s\n' "$file"
}

# ------------------------------------------------------------------------------------------------ one step
# No search repeats in a run: each step gets running numbers of its own. The stack is new, so no earlier run used them.
NEXT_NUMBER=0
FIRST=0
take_numbers() { FIRST=$NEXT_NUMBER; NEXT_NUMBER=$((NEXT_NUMBER + $1)); }

SINCE=""
STEP_NUMBER=0
# Runs one step of k6. Returns 1 when it failed, after counting the failure. Arguments: label (without a comma, because it
# is a field of the results), seconds it takes about, seconds it may take at most, settings for k6.
k6_step() {
  local label="$1" about="$2" limit="$3" code=0 begin=$SECONDS took settings=() setting file row
  shift 3
  for setting in "$@"; do settings+=(-e "$setting"); done
  STEP_NUMBER=$((STEP_NUMBER + 1))
  step "$label (about $about s)"
  docker rm -f "$K6_NAME" >/dev/null 2>&1 || true
  gateway_times >"$WORK_DIR/gateway-before" || : >"$WORK_DIR/gateway-before"
  SINCE="$(date -u -d '-5 seconds' +%Y-%m-%dT%H:%M:%SZ)"
  stack "$limit" run --rm -T --name "$K6_NAME" k6 run --quiet --log-format raw \
    -e "LABEL=$label" "${settings[@]}" /load/search.js >"$WORK_DIR/out" 2>&1 </dev/null || code=$?
  tr -d '\r' <"$WORK_DIR/out" >"$WORK_DIR/lines"
  grep '^SEARCH,' "$WORK_DIR/lines" | cut -d, -f2- >>"$RESULTS/searches.csv" || true
  gateway_times >"$WORK_DIR/gateway-after" || : >"$WORK_DIR/gateway-after"
  gateway_rows "$label" "$WORK_DIR/gateway-before" "$WORK_DIR/gateway-after" | sort | tee -a "$GATEWAY_TABLE"
  took=$((SECONDS - begin))
  measure_memory "$label"

  row="$(grep '^ROW|' "$WORK_DIR/lines" | tail -n 1 | cut -c4- || true)"
  if [ -z "$row" ]; then row="| $label | - | - | - | - | - | - | - | DID NOT END |"; fi
  printf '%s\n' "$row" | tee -a "$TABLE"
  if [ "$code" = "0" ]; then
    pass "$label, after $took s"
    return 0
  fi
  fail "$label, after $took s (k6 ended with $code; 99 is a missed target)"
  # Lines of k6 itself, such as an error in the script, without those of Compose about the container.
  grep -v -E '^(SEARCH,|FAILED,|ROW\||$)| Container |^ *time=.*level=warn' "$WORK_DIR/lines" | tail -n 5 \
    | without_addresses | sed 's/^/      /' >&2 || true
  if grep '^FAILED,' "$WORK_DIR/lines" | cut -d, -f2- >"$WORK_DIR/failed"; then
    cat "$WORK_DIR/failed" >>"$RESULTS/failed.csv"
    printf '      failed searches (number, correlation ID, reason):\n' >&2
    head -n 10 "$WORK_DIR/failed" | sed -E 's/^[^,]*,/      /' >&2
    failed_ids >"$WORK_DIR/ids"
    if [ -s "$WORK_DIR/ids" ]; then
      file="$RESULTS/failed-step-$STEP_NUMBER.txt"
      keep_evidence "$file" "$SINCE" "$WORK_DIR/ids"
    fi
  fi
  return 1
}

# The correlation IDs to look for in the services: every search of the first round that failed, or the first 20 that did.
failed_ids() {
  local first_round
  first_round="$(grep '^SEARCH,' "$WORK_DIR/lines" | awk -F, '$3 != "" && $NF == "wrong" { print $3; exit }')"
  if [ -n "$first_round" ]; then
    grep '^SEARCH,' "$WORK_DIR/lines" | awk -F, -v round="$first_round" '$3 == round { print $(NF - 1) }'
  else
    cut -d, -f3 "$WORK_DIR/failed" | grep -E '^[0-9a-f-]{36}$' | head -n 20 || true
  fi
}

# Tells the stand-in of SkyRoute Air to fail or to work ("Started"), at its address inside the network.
set_air() {
  stack 30 exec -T skyroute-air-wiremock curl -sS -f -o /dev/null --max-time 10 -X PUT \
    -H 'Content-Type: application/json' -d "{\"state\":\"$1\"}" \
    http://127.0.0.1:8080/__admin/scenarios/skyroute-air/state </dev/null
}

# ------------------------------------------------------------------------------------------------ memory
# Service, how often it started again, start time and out-of-memory mark of the measured containers.
starts() {
  # shellcheck disable=SC2046 # one argument for each container
  timeout --foreground 30 docker inspect --format \
    '{{index .Config.Labels "com.docker.compose.service"}} {{.RestartCount}} {{.State.StartedAt}} {{.State.OOMKilled}}' \
    $(stack 30 ps --all --quiet "${MEASURED[@]}") | sort
}

# What a container and, for the three services, its JVM say about memory now: lines "name value", in KB except for the
# counts. tests/load/container-memory.sh explains the first ones.
memory_values() { # service, port of its measurements or nothing
  stack 30 exec -T "$1" sh -s <tests/load/container-memory.sh | tr -d '\r' || true
  if [ -n "$2" ]; then
    metrics "$1" "$2" | awk '
      function add(name) { sum[name] += $NF; seen[name] = 1 }
      /^jvm_memory_used_bytes\{.*area="heap"/ { add("heapUsed") }
      /^jvm_memory_committed_bytes\{.*area="heap"/ { add("heapReserved") }
      /^jvm_memory_committed_bytes\{.*area="nonheap"/ { add("nonHeapReserved") }
      /^jvm_buffer_memory_used_bytes\{.*id="direct"/ { add("directBuffers") }
      /^jvm_threads_live_threads[ {]/ { add("threads") }
      END { for (name in seen) printf "%s %d\n", name, name == "threads" ? sum[name] : sum[name] / 1024 }' || true
  fi
}

# Adds two values to those of a container: "swap", the most of its memory that is known to have been on disk, and
# "own", the most that its program itself held. Older systems keep no highest swap, only the highest sum of memory and
# swap. As the memory alone cannot pass the limit, what the sum has over it was on disk. The system counts a moment
# before it refuses, so up to 16 MB over the limit prove nothing.
with_swap_and_own() {
  awk '
    function most(a, b) { return a + 0 > b + 0 ? a + 0 : b + 0 }
    { value[$1] = $2; print }
    END {
      swap = most(most(value["swapNow"], value["processSwap"]), value["swapHighest"])
      over = value["memoryAndSwapHighest"] - value["limit"]
      if (value["limit"] > 0 && over > 16384) swap = most(swap, over)
      print "swap", swap
      print "own", most(value["anonymous"], value["processHighest"])
    }'
}

# Says in one line what is wrong with the memory of a service: a word for the kind, then the sentence. "cache" is no
# failure. Copies of files also bring a container to its limit, and the system takes them back without any harm. Own memory
# cannot be taken back: it goes to disk (swap), or fills the container. So memory on disk always fails, with its reason, and
# a hit without it fails when the program held 90% of the limit or more.
memory_verdict() { # service
  awk -v service="$1" '
    function text(kb) { return kb < 1024 ? kb " KB" : int(kb / 1024) " MB" }
    { value[$1] = $2 }
    END {
      count = split("limit highest anonymous fileCache limitHits processHighest processSwap heapUsed", needed, " ")
      for (i = 1; i <= count; i++) if (value[needed[i]] !~ /^[0-9]+$/) missing = missing " " needed[i]
      hits = value["limitHits"]
      if (missing != "") print "unreadable " service ": these measurements of its memory cannot be read:" missing
      else if (value["swap"] > 0 && hits == 0)
        print "swap " service " had " text(value["swap"]) " of its memory on disk (swap) without ever being at its limit, so the computer itself was short of memory; close other programs and run the test again"
      else if (value["swap"] > 0 && value["own"] + value["swap"] < 0.9 * value["limit"])
        print "swap " service " had " text(value["swap"]) " of its memory on disk (swap) although it needs only " text(value["own"]) " of its " text(value["limit"]) ": copies of files filled the rest and pushed it out"
      else if (value["swap"] > 0)
        print "swap " service " needs more memory than its " text(value["limit"]) ": " text(value["swap"]) " of it went to disk (swap), and it was at its limit " hits " times"
      else if (hits > 0 && value["own"] >= 0.9 * value["limit"])
        print "own " service " filled its " text(value["limit"]) " with its own memory (" text(value["own"]) ") and was at its limit " hits " times"
      else if (hits > 0)
        print "cache " service " was at its limit " hits " times only with copies of files, which were given back; its own memory was at most " text(value["own"]) " of " text(value["limit"])
    }' "$WORK_DIR/values"
}

MEMORY_FIELDS="limit now highest anonymous fileCache limitHits swapNow swapHighest memoryAndSwapHighest processNow processHighest processSwap heapUsed heapReserved nonHeapReserved directBuffers threads swap own"
MEMORY_SAID=" "

# Fails, or only says something, once for each service and kind: most counters never go down again.
say_once() { # fail or note, service and kind, sentence
  case "$MEMORY_SAID" in *" $2 "*) return ;; esac
  MEMORY_SAID="$MEMORY_SAID$2 "
  if [ "$1" = "fail" ]; then fail "$3"; else printf '      %s\n' "$3"; fi
}

# Reads the memory of the measured containers after a step into memory.csv and checks that of the three services.
measure_memory() { # step
  local service restarts started killed port verdict heap
  starts >"$WORK_DIR/starts-now" || { fail "Docker does not say how the containers are"; return; }
  while read -r service restarts started killed; do
    case "$service" in api-gateway) port=9080 ;; search-service) port=9081 ;; provider-ignav) port=9091 ;; *) port="" ;; esac
    memory_values "$service" "$port" | with_swap_and_own >"$WORK_DIR/values"
    awk -v step="$1" -v service="$service" -v restarts="$restarts" -v killed="$killed" -v fields="$MEMORY_FIELDS" '
      { value[$1] = $2 }
      END {
        line = step "," service "," restarts "," killed
        count = split(fields, field, " ")
        for (i = 1; i <= count; i++) line = line "," value[field[i]]
        print line
      }' "$WORK_DIR/values" >>"$RESULTS/memory.csv"
    if [ -z "$port" ]; then continue; fi
    verdict="$(memory_verdict "$service")"
    case "${verdict%% *}" in
      "") ;;
      cache) say_once note "$service:cache" "${verdict#* }" ;;
      *) say_once fail "$service:${verdict%% *}" "${verdict#* }" ;;
    esac
    heap="$(awk '$1 == "heapUsed" { printf "%d", $2 / 1024 }' "$WORK_DIR/values")"
    if [ "${heap:-0}" -ge "$HEAP_LIMIT_MB" ]; then
      say_once fail "$service:heap" "$service uses $heap MB of heap, not under $HEAP_LIMIT_MB MB"
    fi
  done <"$WORK_DIR/starts-now"
}

# One row for each container from memory.csv: the most of each measurement, and the step after which it was first seen.
memory_table() {
  printf '| Container | Limit | Highest memory | Seen after | Own memory at most | On disk (swap) | Times at its limit | Heap used, reserved | Reserved outside the heap | Threads | Started again | Ended for lack of memory |\n'
  printf '| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |\n'
  awk -F, '
    function mb(kb) { return kb == "" ? "not readable" : kb > 0 && kb < 1024 ? kb " KB" : int(kb / 1024) " MB" }
    function keep(name) { if ($(place[name]) != "" && (most[$2, name] == "" || $(place[name]) + 0 > most[$2, name] + 0)) { most[$2, name] = $(place[name]); return 1 } return 0 }
    NR == 1 { for (i = 5; i <= NF; i++) { name = $i; sub(/Kb$/, "", name); names[i] = name; place[name] = i } next }
    !($2 in known) { known[$2] = 1; order[++n] = $2 }
    {
      for (i = 5; i <= NF; i++) if (keep(names[i]) && names[i] == "highest") after[$2] = $1
      restarts[$2] = $3; if ($4 == "true") killed[$2] = 1
    }
    END {
      for (i = 1; i <= n; i++) {
        c = order[i]
        jvm = most[c, "heapUsed"] != ""
        printf "| %s | %s | %s | %s | %s | %s | %s | %s | %s | %s | %s times | %s |\n", c, mb(most[c, "limit"]), mb(most[c, "highest"]), after[c],
          mb(most[c, "own"]), most[c, "processSwap"] == "" ? "not readable" : most[c, "swap"] == 0 ? "none" : mb(most[c, "swap"]), most[c, "limitHits"] == "" ? "not readable" : most[c, "limitHits"],
          jvm ? mb(most[c, "heapUsed"]) ", " mb(most[c, "heapReserved"]) : "-", jvm ? mb(most[c, "nonHeapReserved"]) : "-",
          jvm ? (most[c, "threads"] == "" ? "not readable" : most[c, "threads"]) : "-", restarts[c], c in killed ? "yes" : "no"
      }
    }' "$RESULTS/memory.csv"
}

# No container may have started again or ended for lack of memory since the first reading.
check_starts() {
  starts >"$WORK_DIR/starts-now" || { fail "Docker does not say how the containers are"; return; }
  if cmp -s "$WORK_DIR/starts-first" "$WORK_DIR/starts-now" && ! grep -q ' true$' "$WORK_DIR/starts-now"; then
    pass "no container started again or ended for lack of memory"
  else
    fail "a container started again or ended for lack of memory: service, starts, start time, lack of memory"
    diff "$WORK_DIR/starts-first" "$WORK_DIR/starts-now" >&2 || true
  fi
}

# ------------------------------------------------------------------------------------------------ large answers
add_large_answers() { # stored or largest
  local site
  for site in ignav serpapi skyroute-air; do
    perl tests/load/large-answers.pl "$site" "$1" | stack 60 exec -T "$site-wiremock" \
      curl -sS -f -o /dev/null --max-time 30 -X POST -H 'Content-Type: application/json' --data-binary @- \
      http://127.0.0.1:8080/__admin/mappings || return 1
  done
}

# The size of an answer of the largest step, asked for once from inside the network.
answer_size() { # service that asks, address, body
  stack 60 exec -T "$1" curl -sS -f -o /dev/null -w '%{size_download}' --max-time 30 -X POST \
    -H 'Content-Type: application/json' -d "$3" "$2" </dev/null
}

check_size() { # name, size, at least, at most
  if [ -n "$2" ] && [ "$2" -ge "$3" ] && [ "$2" -le "$4" ]; then
    printf '      %-42s %s bytes\n' "$1" "$2" | tee -a "$RESULTS/sizes.txt"
  else
    fail "$1 has '$2' bytes, not from $3 to $4"
  fi
}

# Every site must have answered every one of the 20 searches with 200 offers. The answer to the browser counts cards, so
# this is read in the log of search-service; a line that is missing is a failure.
check_largest_load() {
  local ids="$WORK_DIR/largest-ids" wrong
  grep '^SEARCH,' "$WORK_DIR/lines" | awk -F, '{ print $(NF - 1) }' >"$ids" || true
  if [ "$(sort -u "$ids" | grep -c .)" != "20" ]; then
    fail "the largest step has no 20 correlation IDs"
    return
  fi
  stack 60 logs --no-color --no-log-prefix --since "$SINCE" search-service 2>/dev/null >"$WORK_DIR/service-log" || true
  wrong="$(awk '
    function text(name) { return match($0, "\"" name "\":\"[^\"]*\"") ? substr($0, RSTART + length(name) + 4, RLENGTH - length(name) - 5) : "" }
    NR == FNR { ids[++n] = $1; wanted[$1] = 1; next }
    index($0, "\"message\":\"provider outcome\"") && (text("correlationId") in wanted) {
      full = text("status") == "OK" && /"fromCache":false[,}]/ && /"received":200[,}]/
      seen[text("correlationId"), text("provider")] = full ? "good" : text("status") " or not 200 offers"
    }
    END {
      split("IGNAV SERPAPI SKYROUTE_AIR", sites, " ")
      for (i = 1; i <= n; i++) for (s = 1; s <= 3; s++) {
        found = seen[ids[i], sites[s]]
        if (found != "good") print ids[i], sites[s], found == "" ? "no log line" : found
      }
    }' "$ids" "$WORK_DIR/service-log")"
  if [ -z "$wrong" ]; then
    pass "20 searches with 200 new offers from each of the three sites"
  else
    fail "not every site gave 200 new offers in the largest step:"
    head -n 10 <<<"$wrong" | sed 's/^/      /' >&2
  fi
  if grep -q 'OutOfMemoryError' "$WORK_DIR/service-log"; then fail "search-service ran out of memory"; fi
}

largest_load() {
  local one_way='"passengers":{"adults":1,"children":0,"infants":0},"cabin":"ECONOMY","preferredCurrency":"USD"'
  local c2="{\"origin\":\"EZE\",\"destination\":\"MVD\",\"departureDate\":\"2027-01-20\",\"returnDate\":\"2027-02-01\",$one_way}"
  local path="/internal/v1/offers/search"
  step "Sizes of the largest answers"
  check_size "Ignav's stand-in to the adapter" \
    "$(answer_size ignav-wiremock http://127.0.0.1:8080/api/fares/round-trip '{"origin":"EZE","destination":"MVD"}' || true)" \
    900000 "$IGNAV_ANSWER_MAX"
  check_size "The Ignav adapter to search-service" \
    "$(answer_size ignav-wiremock "http://provider-ignav:8091$path" "$c2" || true)" 900000 "$LARGE_ANSWER_MAX"
  check_size "SerpApi's stand-in to search-service" \
    "$(answer_size serpapi-wiremock "http://127.0.0.1:8080$path" "$c2" || true)" "$LARGE_ANSWER_MIN" "$LARGE_ANSWER_MAX"
  check_size "SkyRoute Air's stand-in to search-service" \
    "$(answer_size skyroute-air-wiremock "http://127.0.0.1:8080$path" "$c2" || true)" "$LARGE_ANSWER_MIN" "$LARGE_ANSWER_MAX"

  take_numbers 20
  k6_step "Largest load on memory" 15 90 STEP=largest-load "FIRST=$FIRST" || true
  check_largest_load
}

# ------------------------------------------------------------------------------------------------ the steps, in order
# Shows the measurements side by side and writes them to the results; on GitHub also to the page of the run.
finish() {
  step "Containers"
  check_starts
  {
    printf '## Load test, %s\n\n' "$MODE"
    printf '%s, code %s%s.\n\n' "$(date -u +'%Y-%m-%d %H:%M UTC')" "$(git rev-parse --short HEAD 2>/dev/null || printf 'unknown')" \
      "$([ -z "$(git status --porcelain --untracked-files=no 2>/dev/null)" ] || printf ' with local changes')"
    printf '### Measured by k6\n\n'
    cat "$TABLE"
    printf '\n### Measured by the gateway in the same steps\n\nAlso counts the searches that a step makes before it begins.\n\n'
    cat "$GATEWAY_TABLE"
    printf '\n### Memory\n\nThe most of each measurement, read after every step; all values are in memory.csv.\n\n'
    memory_table
    if [ -s "$RESULTS/sizes.txt" ]; then printf '\n### Sizes of the largest answers\n\n```text\n%s\n```\n' "$(cat "$RESULTS/sizes.txt")"; fi
    if [ "$FAILURES" -gt 0 ]; then printf '\n**%d check(s) failed.**\n' "$FAILURES"; else printf '\nEverything passed.\n'; fi
  } >"$RESULTS/summary.md"
  rm -f "$TABLE" "$RESULTS/sizes.txt"
  printf '\n'
  cat "$RESULTS/summary.md"
  if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then cat "$RESULTS/summary.md" >>"$GITHUB_STEP_SUMMARY"; fi
  if [ "$FAILURES" -gt 0 ]; then
    printf '\nload-test.sh: %d check(s) failed\n' "$FAILURES" >&2
    exit 1
  fi
  printf '\nload-test.sh: all checks passed\n'
  exit 0
}

# Without every site working, the next steps would only fail for the same reason.
wait_for_every_site() { # label, travelers, good searches in a row
  take_numbers $(($2 * 100))
  k6_step "$1" 10 120 STEP=ready "TRAVELERS=$2" "GOOD=$3" "FIRST=$FIRST" || finish
}

new_searches() { # label, how many, one-way or round-trip, ok or failing, about how many seconds
  take_numbers "$2"
  k6_step "$1" "$5" 660 STEP=new "SEARCHES=$2" "TRIP=$3" "AIR=$4" "FIRST=$FIRST" || true
}

if [ "$MODE" = "complete" ]; then
  stored=500 failing=200 rounds=70
else
  stored=200 failing=100 rounds=1
fi
starts >"$WORK_DIR/starts-first" || stop "Docker does not say how the containers are."
set_air Started || stop "SkyRoute Air's stand-in does not take its state."

wait_for_every_site "Warm-up" 10 2

if [ "$MODE" = "complete" ]; then
  new_searches "New one way" 200 one-way ok 80
  new_searches "New round trip" 200 round-trip ok 160
fi

take_numbers 5
k6_step "Stored" 20 240 STEP=stored "SEARCHES=$stored" "FIRST=$FIRST" || true

if [ "$MODE" = "complete" ]; then
  take_numbers 1
  k6_step "Live details of SkyRoute Air" 20 240 STEP=details SEARCHES=100 "FIRST=$FIRST" || true
fi

AIR_FAILING=1
set_air failing || stop "SkyRoute Air's stand-in does not take its state."
new_searches "New one way with SkyRoute Air failing" "$failing" one-way failing $((failing * 4 / 10))
new_searches "New round trip with SkyRoute Air failing" "$failing" round-trip failing $((failing * 8 / 10))
set_air Started || stop "SkyRoute Air's stand-in does not take its state."
AIR_FAILING=0

wait_for_every_site "Recovery of SkyRoute Air" 1 1

take_numbers $((rounds * 20))
k6_step "20 at once ($rounds times)" $((rounds * 4 + 5)) 780 STEP=rounds "ROUNDS=$rounds" "FIRST=$FIRST" || true

if [ "$MODE" = "complete" ]; then
  if add_large_answers stored; then
    take_numbers 1
    k6_step "Largest stored answer" 15 240 STEP=largest-stored SEARCHES=20 "FIRST=$FIRST" || true
  else
    fail "the large answers could not be added to the stand-ins"
  fi
  if add_large_answers largest; then
    largest_load
  else
    fail "the largest answers could not be added to the stand-ins"
  fi
fi

finish

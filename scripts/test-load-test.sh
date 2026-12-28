#!/usr/bin/env bash
# Tests the safety steps and the order of scripts/load-test.sh with an invented Docker: a program called "docker" that
# comes first in the path, writes down every call and answers from the settings of each case. No container is touched and
# no search is made. The script runs in a copy of the few files it needs, so nothing is written in the project.
#
#   bash scripts/test-load-test.sh          # every case, about 5 minutes on Windows
#   bash scripts/test-load-test.sh key      # only the cases with this word in their name
set -euo pipefail

cd "$(dirname "$0")/.."
ONLY="${1:-}"
KEY_MARKER="invented-key-that-must-never-be-printed"
FAILURES=0
CASES=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

mkdir -p "$WORK_DIR/bin" "$WORK_DIR/copy/scripts" "$WORK_DIR/copy/tests/load" "$WORK_DIR/copy/infra/docker-compose"
cp scripts/load-test.sh scripts/require-stand-in.sh "$WORK_DIR/copy/scripts/"
cp tests/load/load.settings tests/load/*.pl tests/load/*.js tests/load/*.sh "$WORK_DIR/copy/tests/load/"
cp infra/docker-compose/docker-compose.yml "$WORK_DIR/copy/infra/docker-compose/"
# A variable that nobody wrote in a list: the script has to find it in the file.
# shellcheck disable=SC2016 # Compose reads it, not this shell
printf '# ${INVENTED_NEW_SETTING:-}\n' >>"$WORK_DIR/copy/infra/docker-compose/docker-compose.yml"

# ---- the invented programs

# shellcheck disable=SC2317,SC2329 # runs as a program of its own, see below
invented_docker() {
  local all=" $* " leaked="" name
  for name in IGNAV_API_KEY IGNAV_DAILY_CAP GATEWAY_PORT INVENTED_NEW_SETTING COMPOSE_PROFILES COMPOSE_FILE; do
    if [ -n "${!name:-}" ]; then leaked="$leaked $name"; fi
  done
  printf 'project=%s settings=%s network=%s real=%s leaked=%s | %s\n' "${COMPOSE_PROJECT_NAME:-}" "${COMPOSE_ENV_FILES:-}" \
    "${SKYROUTE_NETWORK:-}" "${IGNAV_REAL_API:-}" "$leaked" "$*" >>"$FAKE_CALLS"
  if [ -n "${FAKE_FAILS:-}" ] && [[ "$all" == *" $FAKE_FAILS "* ]]; then
    printf '%s\n' "$KEY_MARKER is not for the output of a check" >/dev/null
    return 1
  fi
  if [ "$1" = "ps" ]; then
    [ "${FAKE_NORMAL:-}" != "fail" ] || return 1
    [ -z "${FAKE_NORMAL:-}" ] || printf '%s\n' "$FAKE_NORMAL"
    return 0
  fi
  if [ "$1" = "inspect" ]; then
    local restarts=0
    if [ -n "${FAKE_RESTART:-}" ] && grep -q 'STEP=largest-load' "$FAKE_CALLS"; then restarts=1; fi
    printf '%s 0 2026-12-28T10:00:00Z false\n' api-gateway ignav-wiremock provider-ignav
    printf 'search-service %s 2026-12-28T10:00:00Z false\n' "$restarts"
    return 0
  fi
  if [ "$1" = "rm" ]; then return 0; fi
  # A stack of its own has no containers before "up".
  if [ -n "${COMPOSE_PROJECT_NAME:-}" ] && [[ "$all" == *" ps "* ]] && ! grep -q ' up -d ' "$FAKE_CALLS"; then return 0; fi
  case "$all" in
    *" config "*)
      [ "${FAKE_SETTING:-}" != "fail" ] || return 1
      printf 'services:\n  provider-ignav:\n    environment:\n      IGNAV_API_KEY: %s\n' "$KEY_MARKER"
      [ -z "${FAKE_SETTING:-}" ] || printf '      IGNAV_REAL_API: "%s"\n' "$FAKE_SETTING"
      ;;
    *" run "*) invented_k6 "$@" ;;
    *" logs "*)
      local id site
      if [ -f "$FAKE_CALLS.ids" ]; then
        while read -r id; do
          for site in IGNAV SERPAPI SKYROUTE_AIR; do
            if [ "${FAKE_NO_LINE:-}" = "$site" ]; then FAKE_NO_LINE=""; continue; fi
            printf '{"message":"provider outcome","correlationId":"%s","provider":"%s","status":"OK","latencyMs":9,"attempts":1,"received":200,"offers":200,"leftOut":0,"fromCache":false,"ecs":{}}\n' "$id" "$site"
          done
        done <"$FAKE_CALLS.ids"
      fi
      ;;
    *" ps "*"{{.State}}"*) printf '%s\n' "$FAKE_STATE" ;;
    *" ps --status running "*) [ "$FAKE_STATE" != "running" ] || printf 'invented-id\n' ;;
    *" ps "*) printf 'invented-id\n' ;;
    *"printenv IGNAV_REAL_API "*) printf '%s\n' "$FAKE_ADAPTER" ;;
    *"printenv PROVIDER_SERPAPI_URL "*) printf '%s\n' "$FAKE_SERPAPI" ;;
    *"IGNAV_API_KEY"*) IGNAV_API_KEY="${FAKE_KEY:-}" bash -c "${!#}" ;;
    *"127.0.0.1/9081"*)
      # shellcheck disable=SC2086 # three words for each limit
      printf 'skyroute_quota_cutoff{limit="%s",provider="%s"} %s\n' \
        ${FAKE_ALLOWED:-day IGNAV 30.0 failed IGNAV 30.0 lifetime IGNAV 900.0 day SERPAPI 30.0 failed SERPAPI 30.0 month SERPAPI 225.0}
      # shellcheck disable=SC2086
      printf 'skyroute_quota_used{limit="%s",provider="%s"} %s\n' ${FAKE_USED:-day IGNAV 0.0 failed IGNAV 0.0 lifetime IGNAV 2.0 day SERPAPI 0.0 failed SERPAPI 0.0 month SERPAPI 0.0}
      printf 'jvm_memory_used_bytes{area="heap",id="Eden Space"} %s\n' "${FAKE_HEAP:-1.6371536E7}"
      printf 'jvm_memory_committed_bytes{area="%s",id="invented"} 1.048576E8\n' heap nonheap
      printf 'jvm_buffer_memory_used_bytes{id="direct"} 2097152.0\njvm_threads_live_threads 77.0\n'
      ;;
    *"127.0.0.1/90"*) printf 'jvm_memory_used_bytes{area="heap",id="Eden Space"} 1.6371536E7\n' ;;
    *" exec -T "*" sh -s ")
      # The real reader, on the invented system files of this service.
      local service files
      service="$(sed -E 's/.* exec -T ([^ ]+) .*/\1/' <<<"$all")"
      files="$FAKE_SYSTEMS/${FAKE_SYSTEM:-normal}/$service"
      [ -d "$files" ] || files="$FAKE_SYSTEMS/normal/$service"
      sh -s -- "$files"
      ;;
    *"size_download"*) printf '1900000' ;;
    *"/__admin/mappings"*) cat >/dev/null ;;
    *"/__admin/scenarios/"* | *" build "* | *" pull "* | *" up "* | *" down "*) ;;
    *)
      printf 'unexpected docker command: %s\n' "$*" >&2
      return 1
      ;;
  esac
}

# One step of k6: a line for each of its searches and one for the table.
# shellcheck disable=SC2317,SC2329
invented_k6() {
  local all=" $* " step="" i id result=good code=0
  step="$(sed -E 's/.* STEP=([^ ]+) .*/\1/' <<<"$all")"
  if [ -n "${FAKE_SIGNAL:-}" ] && [ "$step" = "new" ]; then
    kill -s "$FAKE_SIGNAL" "$(cat "$FAKE_CALLS.pid")"
    return 105
  fi
  if [[ "$all" == *" ${FAKE_K6_FAILS:-never} "* ]]; then result=wrong code=99; fi
  : >"$FAKE_CALLS.ids"
  for ((i = 0; i < 20; i++)); do
    id="$(printf '00000000-0000-4000-8000-%012d' "$i")"
    printf '%s\n' "$id" >>"$FAKE_CALLS.ids"
    printf 'SEARCH,label,,%d,200,100,40,OK/40/new,OK/30/new,OK/10/new,%s,%s\n' "$i" "$id" "$result"
    [ "$result" = "good" ] || printf 'FAILED,label,%d,%s,IGNAV is ERROR\n' "$i" "$id" >&2
  done
  printf 'ROW| label %s | 20 of 20 | 100%% | 1 ms | 1 ms | 1 ms | 1 ms | target | passed |\n' "$step"
  return "$code"
}

{
  printf '#!/usr/bin/env bash\nset -u\n'
  declare -f invented_k6 invented_docker
  printf 'invented_docker "$@"\n'
} >"$WORK_DIR/bin/docker"
printf '#!/usr/bin/env bash\nexit 0\n' >"$WORK_DIR/bin/sleep"
printf '#!/usr/bin/env bash\nprintf "{}"\n' >"$WORK_DIR/bin/curl"
chmod +x "$WORK_DIR/bin/docker" "$WORK_DIR/bin/sleep" "$WORK_DIR/bin/curl"

# ---- the invented system files of the containers

# system <name> <service> <older|newer> <highest> <anonymous> <hits> <swap now> <highest swap or sum> <highest of the
# process> <swap of the process>: the memory of one container in MB, with a limit of 704, as Linux shows it in its older
# layout (Docker Desktop on Windows here) or its newer one (GitHub). A service without files of its own has those of
# "normal".
system() {
  local root="$WORK_DIR/systems/$1/$2" mb=1048576 folder
  mkdir -p "$root/proc/1"
  printf 'Name:\tjava\nVmHWM:\t%s kB\nVmRSS:\t%s kB\nVmSwap:\t%s kB\n' $((${9} * 1024)) $((${9} * 1024)) $((${10} * 1024)) >"$root/proc/1/status"
  if [ "$3" = "newer" ]; then
    folder="$root/sys/fs/cgroup"
    mkdir -p "$folder"
    printf '%s\n' $((704 * mb)) >"$folder/memory.max"
    printf '%s\n' $(($4 * mb)) | tee "$folder/memory.current" >"$folder/memory.peak"
    printf 'anon %s\nfile %s\nanon_thp 0\n' $(($5 * mb)) $((($4 - $5) * mb)) >"$folder/memory.stat"
    printf 'low 0\nhigh 0\nmax %s\noom 0\noom_kill 0\n' "$6" >"$folder/memory.events"
    printf '%s\n' $(($7 * mb)) >"$folder/memory.swap.current"
    printf '%s\n' $(($8 * mb)) >"$folder/memory.swap.peak"
  else
    folder="$root/sys/fs/cgroup/memory"
    mkdir -p "$folder"
    printf '%s\n' $((704 * mb)) >"$folder/memory.limit_in_bytes"
    printf '%s\n' $(($4 * mb)) | tee "$folder/memory.usage_in_bytes" >"$folder/memory.max_usage_in_bytes"
    printf 'cache 1\nrss 1\nswap 1\ntotal_cache %s\ntotal_rss %s\ntotal_swap %s\n' $((($4 - $5) * mb)) $(($5 * mb)) $(($7 * mb)) >"$folder/memory.stat"
    printf '%s\n' "$6" >"$folder/memory.failcnt"
    printf '%s\n' $(($8 * mb)) >"$folder/memory.memsw.max_usage_in_bytes"
  fi
}
for service in api-gateway search-service provider-ignav ignav-wiremock; do
  system normal "$service" newer 420 400 0 0 0 410 0
  #                                             highest anonymous hits swap highest-swap/sum process process-swap
  system older-normal "$service" older 420 400 0 0 420 410 0
  system older-files "$service" older 704 300 5000 0 712 330 0
  system newer-files "$service" newer 704 300 5000 0 0 330 0
done
system older-swap search-service older 704 690 1705 12 719 707 13
system older-swapped-before search-service older 704 600 300 0 760 700 0
system newer-swapped-before search-service newer 704 600 300 0 40 700 0
system full search-service newer 704 690 9 0 0 700 0
system pushed-out search-service newer 704 200 900 9 9 220 9
system computer-short search-service older 420 400 0 5 425 410 5
system gateway-swap api-gateway newer 704 690 40 8 8 700 8
system adapter-swap provider-ignav newer 704 690 40 8 8 700 8
system stand-in-swap ignav-wiremock newer 704 690 40 8 8 700 8
system no-counters search-service newer 420 400 0 0 0 410 0
rm "$WORK_DIR/systems/no-counters/search-service/sys/fs/cgroup/memory.events"

# ---- running a case

CASE="" OUTPUT="" CODE=0 SKIPPED=0
CALLS="$WORK_DIR/calls"

# run_case <name> <complete|short> [NAME=value...]: runs the script with these settings. The shell of the case also holds
# a key and other values that must not reach the test.
run_case() {
  CASE="$1"
  local mode="$2"
  shift 2
  SKIPPED=0
  if [ -n "$ONLY" ] && [[ "$CASE" != *"$ONLY"* ]]; then
    SKIPPED=1
    return
  fi
  CASES=$((CASES + 1))
  : >"$CALLS"
  rm -f "$CALLS.ids"
  CODE=0
  OUTPUT="$(env -u GITHUB_ACTIONS -u CI -u GITHUB_STEP_SUMMARY \
    PATH="$WORK_DIR/bin:$PATH" FAKE_CALLS="$CALLS" KEY_MARKER="$KEY_MARKER" \
    FAKE_SYSTEMS="$WORK_DIR/systems" FAKE_SETTING=false FAKE_STATE=running FAKE_ADAPTER=false FAKE_SERPAPI=http://serpapi-wiremock:8080 \
    IGNAV_API_KEY="$KEY_MARKER" IGNAV_DAILY_CAP=9999 GATEWAY_PORT=9999 INVENTED_NEW_SETTING=set COMPOSE_PROFILES=load \
    COMPOSE_FILE=another.yml "$@" \
    bash -c 'echo $$ >"$FAKE_CALLS.pid"; exec bash "$0" "$1"' "$WORK_DIR/copy/scripts/load-test.sh" "$mode" 2>&1 </dev/null)" || CODE=$?
  if grep -q "$KEY_MARKER" <<<"$OUTPUT"; then wrong "the key was printed"; fi
}

WRONG=""
wrong() { WRONG="$WRONG
      $1"; }

called() { grep -q -E -- "$1" "$CALLS"; }
expect_code() { [ "$CODE" = "$1" ] || wrong "it ended with $CODE, not $1"; }
expect_text() { grep -q -F -- "$1" <<<"$OUTPUT" || wrong "it does not say: $1"; }
expect_no_search() { ! called ' run .*k6 ' || wrong "it started a search"; }
# Nothing at all was asked of Compose that changes a stack.
expect_untouched() { ! called '\| (rm|stop|restart) |compose .* (up|down|build|pull|run|start|stop|restart|rm|kill|create)( |$)' || wrong "it changed a stack"; }
expect_removed() {
  local last
  last="$(grep -n -E 'compose .* (up|run|exec) ' "$CALLS" | tail -n 1 | cut -d: -f1)"
  tail -n "+${last:-1}" "$CALLS" | grep -q -E 'compose .* down --volumes --remove-orphans$' \
    || wrong "it did not remove its containers, network and data at the end"
  tail -n "+${last:-1}" "$CALLS" | grep -q -E '\| rm -f skyroute-load-k6$' || wrong "it did not remove its k6 container"
}
# Every call of Compose works on the project, the network and the settings of the load test, and no value of the owner's
# shell reaches it. Nothing else is stopped or removed, and no counter is touched.
expect_own_stack() {
  local other
  other="$(grep 'compose ' "$CALLS" | grep -v -E '^project=skyroute-load settings=tests/load/load.settings network=skyroute-load real=false leaked= \|' || true)"
  if [ -n "$other" ]; then wrong "Compose was called with another project, network, settings file or value: $(head -n 1 <<<"$other")"; fi
  expect_no_other_change
}
expect_job_stack() {
  if grep 'compose ' "$CALLS" | grep -v -q '^project= settings= network= '; then wrong "it did not use the stack of the job"; fi
  ! called 'compose .* (up|down|build|pull|stop|restart|rm|kill)( |$)' || wrong "it started, stopped or removed the stack of the job"
  expect_no_other_change
}
expect_no_other_change() {
  if grep -E '\| (rm|stop|kill|volume|network|system) ' "$CALLS" | grep -v -q '| rm -f skyroute-load-k6$'; then
    wrong "it removed something that is not its own"
  fi
  ! called 'redis' || wrong "it used Redis, where the counters are"
}

done_case() {
  if [ "$SKIPPED" = "1" ]; then WRONG="" && return; fi
  if [ -z "$WRONG" ]; then
    printf 'PASS  %s\n' "$CASE"
  else
    printf 'FAIL  %s:%s\n' "$CASE" "$WRONG" >&2
    if [ -n "${SHOW_OUTPUT:-}" ]; then printf '%s\n' "$OUTPUT" >&2; fi
    FAILURES=$((FAILURES + 1))
  fi
  WRONG=""
}

# stops_before_the_start <text>: nothing was started or removed.
stops_before_the_start() {
  if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "$1" && expect_no_search && expect_untouched && expect_no_other_change; fi
  done_case
}
# stops_before_the_search <text>: its own stack had started, and it was removed again.
stops_before_the_search() {
  if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "$1" && expect_no_search && expect_removed && expect_own_stack; fi
  done_case
}

# ---- how it is called

for argument in "" everything; do
  run_case "called with '$argument'" "$argument"
  if [ "$SKIPPED" = "0" ]; then
    expect_code 2
    expect_text 'complete|short'
    [ ! -s "$CALLS" ] || wrong "it used Docker"
  fi
  done_case
done

# ---- step 1: your stack

run_case "your stack running" complete FAKE_NORMAL=skyroute-redis-1
[ "$SKIPPED" = "1" ] || ! called 'compose ' || wrong "it used Compose"
stops_before_the_start "--profile apps --profile observability stop"
run_case "your stack running, short outside GitHub" short FAKE_NORMAL=skyroute-redis-1
stops_before_the_start "Your stack is running"
run_case "Docker not answering" complete FAKE_NORMAL=fail
stops_before_the_start "Docker does not say"

# ---- step 4: the settings

run_case "real calls on in the settings" complete FAKE_SETTING=true
stops_before_the_start "Real Ignav calls are not off"
run_case "real calls not exactly off in the settings" complete FAKE_SETTING=FALSE
stops_before_the_start "Real Ignav calls are not off"
run_case "settings without the line of real calls" complete FAKE_SETTING=
stops_before_the_start "do not say whether real Ignav calls are on"
run_case "settings not readable" complete FAKE_SETTING=fail
stops_before_the_start "do not say whether real Ignav calls are on"

# ---- step 6: the running adapter and SerpApi

run_case "adapter not running" complete FAKE_STATE=exited
stops_before_the_search "The Ignav adapter is not running"
run_case "running adapter with real calls on" complete FAKE_ADAPTER=true
stops_before_the_search "started with real calls on"
run_case "running adapter not readable" complete "FAKE_FAILS=provider-ignav printenv"
stops_before_the_search "cannot be read"
run_case "adapter with a key" complete "FAKE_KEY=$KEY_MARKER"
stops_before_the_search "has a key"
run_case "key of the adapter not readable" complete "FAKE_FAILS=provider-ignav bash"
stops_before_the_search "has a key, or it cannot be read"
run_case "SerpApi with another address" complete FAKE_SERPAPI=https://serpapi.example.com
stops_before_the_search "SerpApi is not that of its stand-in"

# ---- step 7: the allowance

used() { # used of: day IGNAV, failed IGNAV, lifetime IGNAV, day SERPAPI, failed SERPAPI, month SERPAPI
  printf 'FAKE_USED=day IGNAV %s failed IGNAV %s lifetime IGNAV %s day SERPAPI %s failed SERPAPI %s month SERPAPI %s' "$@"
}
run_case "too little allowance: Ignav, day" complete "$(used 11.0 0.0 0.0 0.0 0.0 0.0)"
stops_before_the_search 'IGNAV has room for only 19 calls at its limit "day" (11 of 30 used)'
run_case "too little allowance: Ignav, failed calls" complete "$(used 0.0 11.0 0.0 0.0 0.0 0.0)"
stops_before_the_search 'IGNAV has room for only 19 calls at its limit "failed"'
run_case "too little allowance: Ignav, lifetime" complete "$(used 0.0 0.0 881.0 0.0 0.0 0.0)"
stops_before_the_search 'IGNAV has room for only 19 calls at its limit "lifetime" (881 of 900 used)'
run_case "too little allowance: SerpApi, day" complete "$(used 0.0 0.0 0.0 30.0 0.0 0.0)"
stops_before_the_search 'SERPAPI has room for only 0 calls at its limit "day"'
run_case "too little allowance: SerpApi, failed calls" complete "$(used 0.0 0.0 0.0 0.0 11.0 0.0)"
stops_before_the_search 'SERPAPI has room for only 19 calls at its limit "failed"'
run_case "too little allowance: SerpApi, month" complete "$(used 0.0 0.0 0.0 0.0 0.0 206.0)"
stops_before_the_search 'SERPAPI has room for only 19 calls at its limit "month"'
run_case "allowance not a number" complete "$(used 0.0 0.0 NaN 0.0 0.0 0.0)"
stops_before_the_search "cannot be read: unreadable IGNAV lifetime"
run_case "allowance without a limit of Ignav" complete "FAKE_ALLOWED=day IGNAV 30.0 failed IGNAV 30.0 day SERPAPI 30.0 failed SERPAPI 30.0 month SERPAPI 225.0"
stops_before_the_search "cannot be read: unreadable IGNAV limits"
run_case "allowance without SerpApi" complete "FAKE_ALLOWED=day IGNAV 30.0 failed IGNAV 30.0 lifetime IGNAV 900.0"
stops_before_the_search "cannot be read: unreadable SERPAPI limits"
run_case "allowance without one of the counts" complete "FAKE_USED=day IGNAV 0.0 lifetime IGNAV 0.0 day SERPAPI 0.0 failed SERPAPI 0.0 month SERPAPI 0.0"
stops_before_the_search "cannot be read: unreadable IGNAV failed"

# ---- whole runs

steps_of() { { grep -o -E ' STEP=[^ ]+' "$CALLS" || true; } | cut -d= -f2 | tr '\n' ' '; }
states_of() { { grep -o -E '"state":"[A-Za-z]+"' "$CALLS" || true; } | cut -d'"' -f4 | tr '\n' ' '; }

run_case "complete run with exactly 20 calls free" complete "$(used 10.0 10.0 880.0 10.0 10.0 205.0)"
if [ "$SKIPPED" = "0" ]; then
  expect_code 0
  expect_text "all checks passed"
  expect_text "up -d"
  expect_removed
  expect_own_stack
  steps="$(steps_of)"
  [ "$steps" = "ready new new stored details new new ready rounds largest-stored largest-load " ] || wrong "its steps were: $steps"
  called 'STEP=new .*SEARCHES=200 .*TRIP=round-trip .*AIR=failing' || wrong "no round trips with SkyRoute Air failing"
  called 'STEP=rounds .*ROUNDS=70 ' || wrong "not 70 rounds"
  [ "$(states_of)" = "Started failing Started " ] || wrong "SkyRoute Air was told: $(states_of)"
fi
done_case

run_case "short run outside GitHub" short
if [ "$SKIPPED" = "0" ]; then
  expect_code 0
  expect_removed
  expect_own_stack
  steps="$(steps_of)"
  [ "$steps" = "ready stored new new ready rounds " ] || wrong "its steps were: $steps"
fi
done_case

run_case "a missed target: the next steps still run" short FAKE_K6_FAILS=STEP=stored
if [ "$SKIPPED" = "0" ]; then
  expect_code 1
  expect_text "00000000-0000-4000-8000-000000000003"
  expect_text "log lines and times of these searches"
  steps="$(steps_of)"
  [ "$steps" = "ready stored new new ready rounds " ] || wrong "its steps were: $steps"
  expect_removed
  expect_own_stack
fi
done_case

run_case "sites that do not get ready: the run ends there" short FAKE_K6_FAILS=STEP=ready
if [ "$SKIPPED" = "0" ]; then
  expect_code 1
  [ "$(steps_of)" = "ready " ] || wrong "its steps were: $(steps_of)"
  expect_removed
fi
done_case

run_case "largest load without the log line of a site" complete FAKE_NO_LINE=SERPAPI
if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "SERPAPI no log line" && expect_removed; fi
done_case
run_case "a container that started again" complete FAKE_RESTART=yes
if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "a container started again" && expect_removed; fi
done_case

# ---- the memory of the services

# memory_case <name> <system> <failures> [text...]: a short run whose containers have these system files. Every text must be
# in the output, and exactly so many checks may fail. With WHOLE=1 every step runs, so that a failure is also counted only
# once although the counters are read after each of them; otherwise the run ends after its first step, which is faster and
# adds one failure of its own.
memory_case() {
  local failures="$3" text settings=("FAKE_SYSTEM=$2")
  if [ -z "${WHOLE:-}" ]; then
    settings+=(FAKE_K6_FAILS=STEP=ready)
    failures=$((failures + 1))
  fi
  run_case "memory: $1" short "${settings[@]}"
  shift 3
  if [ "$SKIPPED" = "0" ]; then
    for text in "$@"; do expect_text "$text"; done
    if [ "$failures" = "0" ]; then expect_code 0; else expect_code 1 && expect_text "load-test.sh: $failures check(s) failed"; fi
    expect_removed
  fi
  done_case
}
WHOLE=1 memory_case "nothing unusual, newer system" normal 0 "| search-service | 704 MB | 420 MB | Warm-up | 410 MB | none | 0 | 15 MB, 100 MB | 100 MB | 77 | 0 times | no |"
memory_case "nothing unusual, older system" older-normal 0 "| search-service | 704 MB | 420 MB | Warm-up | 410 MB | none | 0 |"
WHOLE=1 memory_case "at the limit only with copies of files, older system" older-files 0 \
  "search-service was at its limit 5000 times only with copies of files, which were given back; its own memory was at most 330 MB of 704 MB"
memory_case "at the limit only with copies of files, newer system" newer-files 0 "provider-ignav was at its limit 5000 times only with copies of files"
WHOLE=1 memory_case "search-service on disk now" older-swap 1 "search-service needs more memory than its 704 MB: 13 MB of it went to disk (swap), and it was at its limit 1705 times"
memory_case "search-service on disk before, older system" older-swapped-before 1 "search-service needs more memory than its 704 MB: 56 MB of it"
memory_case "search-service on disk before, newer system" newer-swapped-before 1 "search-service needs more memory than its 704 MB: 40 MB of it"
memory_case "search-service full of its own memory" full 1 "search-service filled its 704 MB with its own memory (700 MB) and was at its limit 9 times"
memory_case "search-service pushed out by copies of files" pushed-out 1 "although it needs only 220 MB of its 704 MB: copies of files filled the rest"
memory_case "computer short of memory" computer-short 1 "search-service had 5 MB of its memory on disk (swap) without ever being at its limit, so the computer itself was short"
memory_case "gateway on disk" gateway-swap 1 "api-gateway needs more memory than its 704 MB"
memory_case "adapter on disk" adapter-swap 1 "provider-ignav needs more memory than its 704 MB"
memory_case "a stand-in on disk is shown but no failure" stand-in-swap 0 "| ignav-wiremock | 704 MB | 704 MB | Warm-up | 700 MB | 8 MB | 40 | - | - | - | 0 times | no |"
memory_case "counter not readable" no-counters 1 "search-service: these measurements of its memory cannot be read: limitHits"
run_case "memory: heap over its limit" short FAKE_HEAP=4.1E8 FAKE_K6_FAILS=STEP=ready
if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "search-service uses 391 MB of heap, not under 384 MB" && expect_removed; fi
done_case

# ---- step 8: after an error and an interruption

run_case "stack that does not start" complete FAKE_FAILS=up
stops_before_the_search "did not become healthy"
run_case "images that cannot be built" complete FAKE_FAILS=build
if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_no_search && expect_own_stack && { called ' down ' || wrong "it did not clean up"; }; fi
done_case
run_case "old stack that cannot be removed" complete FAKE_FAILS=down
if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_text "not everything of skyroute-load was removed" && expect_no_search; fi
done_case
run_case "interrupted with Ctrl+C" complete FAKE_SIGNAL=INT
if [ "$SKIPPED" = "0" ]; then expect_code 130 && expect_removed && expect_own_stack; fi
done_case
run_case "ended by another program" complete FAKE_SIGNAL=TERM
if [ "$SKIPPED" = "0" ]; then expect_code 143 && expect_removed && expect_own_stack; fi
done_case

# ---- GitHub

run_case "short on GitHub uses the stack of the job" short GITHUB_ACTIONS=true FAKE_NORMAL=skyroute-redis-1
if [ "$SKIPPED" = "0" ]; then expect_code 0 && expect_job_stack && expect_text "all checks passed"; fi
done_case
run_case "short on GitHub, interrupted while SkyRoute Air fails" short GITHUB_ACTIONS=true FAKE_SIGNAL=INT
if [ "$SKIPPED" = "0" ]; then
  expect_code 130
  expect_job_stack
  [ "$(states_of)" = "Started failing Started " ] || wrong "SkyRoute Air was told: $(states_of)"
fi
done_case
for case in "real calls on|FAKE_SETTING=true" "adapter not running|FAKE_STATE=exited" "adapter with a key|FAKE_KEY=$KEY_MARKER" \
  "too little allowance|$(used 11.0 0.0 0.0 0.0 0.0 0.0)"; do
  run_case "short on GitHub, ${case%%|*}" short GITHUB_ACTIONS=true "${case#*|}"
  if [ "$SKIPPED" = "0" ]; then expect_code 1 && expect_no_search && expect_job_stack; fi
  done_case
done
for value in GITHUB_ACTIONS=TRUE GITHUB_ACTIONS=1 GITHUB_ACTIONS=yes GITHUB_ACTIONS= CI=true; do
  run_case "short with $value is not GitHub" short "$value" FAKE_NORMAL=skyroute-redis-1
  stops_before_the_start "Your stack is running"
done
run_case "complete on GitHub still uses its own stack" complete GITHUB_ACTIONS=true FAKE_NORMAL=skyroute-redis-1
stops_before_the_start "Your stack is running"

if [ "$CASES" = "0" ]; then
  printf 'test-load-test.sh: no case has "%s" in its name\n' "$ONLY" >&2
  exit 1
fi
if [ "$FAILURES" -gt 0 ]; then
  printf 'test-load-test.sh: %d case(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'test-load-test.sh: all %d cases passed\n' "$CASES"

#!/usr/bin/env bash
# Tests scripts/redis-keeps-up.sh with invented checks and an invented Redis. No container is needed and none is touched.
#
#   bash scripts/test-redis-keeps-up.sh
set -euo pipefail

cd "$(dirname "$0")/.."
# shellcheck source=scripts/redis-keeps-up.sh
. scripts/redis-keeps-up.sh

WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
WRONG=0

# The invented Redis: the count of the service, and the stored keys.
SLOW=0
redis_failures() { printf '%s' "$SLOW"; }
stored_keys() { cat "$WORK_DIR/stored"; }
forget_keys() { while read -r key; do sed -i "/^$key\$/d" "$WORK_DIR/stored"; done; }
sleep() { :; }

pass() { printf 'PASS  %s\n' "$*"; }
fail() {
  printf 'FAIL  %s\n' "$*" >&2
  FAILURES=$((FAILURES + 1))
}

# Each of these is the checks of one step. RUNS says how many times they ran.
all_pass() { RUNS=$((RUNS + 1)); pass "fine"; }
real_failure() { RUNS=$((RUNS + 1)); fail "broken"; }
slow_once() {
  RUNS=$((RUNS + 1))
  echo search:new >>"$WORK_DIR/stored"
  if [ "$RUNS" = "1" ]; then SLOW=$((SLOW + 2)); fail "partial"; else pass "complete"; fi
}
slow_once_and_broken() { RUNS=$((RUNS + 1)); [ "$RUNS" != "1" ] || SLOW=$((SLOW + 1)); fail "broken"; }
slow_but_passing() { RUNS=$((RUNS + 1)); SLOW=$((SLOW + 1)); pass "fine"; }
always_slow() { RUNS=$((RUNS + 1)); SLOW=$((SLOW + 1)); SECONDS=$((SECONDS + 25)); fail "partial"; }
count_goes_back() { RUNS=$((RUNS + 1)); SLOW=0; fail "broken"; }
count_unreadable() { RUNS=$((RUNS + 1)); SLOW=""; fail "broken"; }
sets_variable() { RUNS=$((RUNS + 1)); OFFER_ID="offer-$RUNS"; pass "fine"; }

# expect <case> <checks> <runs> <failures counted> <times started again>
expect() {
  local name="$1" got
  FAILURES=3 RUNS=0 STARTED_AGAIN=0 SLOW=7
  printf 'search:old\n' >"$WORK_DIR/stored"
  with_redis "$2" >"$WORK_DIR/output"
  got="$RUNS run(s), $((FAILURES - 3)) failure(s), started again $STARTED_AGAIN time(s)"
  if [ "$got" = "$3 run(s), $4 failure(s), started again $5 time(s)" ]; then
    printf 'PASS  %s: %s\n' "$name" "$got"
  else
    printf 'FAIL  %s: %s\n' "$name" "$got" >&2
    WRONG=$((WRONG + 1))
  fi
}

# also <case> <command...>: something else that must be true after the last case.
also() {
  local name="$1"
  shift
  if "$@"; then printf 'PASS    %s\n' "$name"; else printf 'FAIL    %s\n' "$name" >&2; WRONG=$((WRONG + 1)); fi
}

expect "checks that pass"                                  all_pass             1 0 0
expect "a failure while Redis kept up counts at once"      real_failure         1 1 0
expect "a failure while Redis was slow, then fine"         slow_once            2 0 1
also   "the first run is printed as not counted"           grep -q 'was: partial' "$WORK_DIR/output"
also   "no line of it looks like a failure"                test "$(grep -c '^FAIL' "$WORK_DIR/output")" = 0
also   "the second run started without the stored search"  test "$(grep -c '^search:new$' "$WORK_DIR/stored")" = 1
also   "what was stored before is still there"             grep -q '^search:old$' "$WORK_DIR/stored"
expect "a real failure is not hidden by a slow Redis"      slow_once_and_broken 2 1 1
also   "the failure is printed"                            grep -q '^FAIL  broken' "$WORK_DIR/output"
expect "slow, but every check passed"                      slow_but_passing     1 0 0
expect "always slow: a failure after the time limit"       always_slow          3 1 2
expect "the count starts from zero (a restarted service)"  count_goes_back      1 1 0
expect "the count cannot be read"                          count_unreadable     1 1 0
expect "the checks set a variable"                         sets_variable        1 0 0
also   "later steps see it"                                test "$OFFER_ID" = "offer-1"

if [ "$WRONG" -gt 0 ]; then
  printf 'test-redis-keeps-up.sh: %d case(s) failed\n' "$WRONG" >&2
  exit 1
fi
printf 'test-redis-keeps-up.sh: all cases passed\n'

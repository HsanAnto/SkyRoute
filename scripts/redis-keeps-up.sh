# shellcheck shell=bash
# Sourced by verify.sh. Runs the checks that need Redis, and tells a Redis that was slow for a moment from a real failure.
#
# search-service gives every use of Redis 200 ms. On a busy computer Redis can take longer once. The service then refuses
# the sites with an allowance, as designed: the search is PARTIAL, nothing is stored and those sites are not called, so
# the checks of the repeated search and of the trace fail as well. The service counts each such use, and that count is
# what decides here, not a fixed time.
#
# Needs from the caller: FAILURES, WORK_DIR, and the functions redis_failures (prints the count, or nothing when it cannot
# be read), stored_keys (prints the keys of stored results and links) and forget_keys (deletes the keys it reads).

# How long the checks of one step may start again, counted from their first start. After that a failure is a failure.
REDIS_SLOW_MAX_S="${REDIS_SLOW_MAX_S:-60}"
# How many times checks started again; verify.sh prints it at the end.
STARTED_AGAIN=0

# with_redis <function with the checks of one step>
#
# The checks count as they are, unless one failed AND the service counted a slow or failed use of Redis meanwhile. Then
# what they stored is deleted and they run again from the start. The failures of a run that does not count are printed.
with_redis() {
  local checks="$1" started=$SECONDS failures_before=$FAILURES slow_before slow_after
  while true; do
    slow_before="$(redis_failures)"
    stored_keys | sort >"$WORK_DIR/keys-before"
    # Not in a subshell: the checks set variables that later steps read.
    "$checks" >"$WORK_DIR/checks" 2>&1
    slow_after="$(redis_failures)"
    if [ "$FAILURES" = "$failures_before" ] || [ -z "$slow_before" ] || [ -z "$slow_after" ] \
      || [ "$slow_after" -le "$slow_before" ] || [ $((SECONDS - started)) -ge "$REDIS_SLOW_MAX_S" ]; then
      cat "$WORK_DIR/checks"
      rm "$WORK_DIR/checks"
      return 0
    fi
    printf '      %d use(s) of Redis failed or took over 200 ms meanwhile, so these checks start again. Not counted:\n' \
      $((slow_after - slow_before))
    grep '^FAIL' "$WORK_DIR/checks" | sed 's/^FAIL /      was:/'
    FAILURES=$failures_before
    STARTED_AGAIN=$((STARTED_AGAIN + 1))
    stored_keys | sort | comm -13 "$WORK_DIR/keys-before" - | forget_keys
    sleep 1
  done
}

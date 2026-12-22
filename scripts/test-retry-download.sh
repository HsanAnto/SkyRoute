#!/usr/bin/env bash
# Tests scripts/retry-download.sh with commands that fail a set number of times. Nothing is downloaded.
#
#   bash scripts/test-retry-download.sh
set -uo pipefail

cd "$(dirname "$0")/.."
COUNT="$(mktemp)"
trap 'rm -f "$COUNT"' EXIT
export COUNT RETRY_WAIT_S=0
FAILURES=0

# check <name> <failures before a success> <expected exit code> <expected attempts>
check() {
  : >"$COUNT"
  FAIL_TIMES="$2" bash scripts/retry-download.sh bash -c \
    'echo x >>"$COUNT"; [ "$(wc -l <"$COUNT")" -gt "$FAIL_TIMES" ] || exit 7' 2>/dev/null
  local status=$? attempts
  attempts="$(wc -l <"$COUNT" | tr -d ' ')"
  if [ "$status" = "$3" ] && [ "$attempts" = "$4" ]; then
    echo "PASS  $1"
  else
    echo "FAIL  $1: exit code $status after $attempts attempt(s), expected $3 after $4"
    FAILURES=$((FAILURES + 1))
  fi
}

check "a success runs once" 0 0 1
check "one failure is retried" 1 0 2
check "two failures are retried" 2 0 3
check "three failures end with the exit code of the command" 3 7 3

bash scripts/retry-download.sh 2>/dev/null
if [ "$?" = 2 ]; then echo "PASS  no command is an error"; else echo "FAIL  no command is an error"; FAILURES=$((FAILURES + 1)); fi

[ "$FAILURES" = 0 ] || exit 1
echo "test-retry-download.sh: all checks passed"

#!/usr/bin/env bash
# Runs a command that only downloads or builds from downloads, up to 3 times, waiting 10 s and then 20 s in between.
# Never use it for tests: a test that passes on a second attempt would hide a real failure.
#
#   bash scripts/retry-download.sh <command> [arguments...]
#
# Environment: RETRY_WAIT_S, the first wait in seconds (default 10; the second wait is twice as long).
set -uo pipefail

ATTEMPTS=3
WAIT_S="${RETRY_WAIT_S:-10}"

if [ "$#" -eq 0 ]; then
  echo "usage: retry-download.sh <command> [arguments...]" >&2
  exit 2
fi

for ((attempt = 1; attempt <= ATTEMPTS; attempt++)); do
  "$@"
  status=$?
  [ "$status" -ne 0 ] || exit 0
  echo "Attempt $attempt of $ATTEMPTS failed with exit code $status: $1" >&2
  if [ "$attempt" -lt "$ATTEMPTS" ]; then sleep $((attempt * WAIT_S)); fi
done
exit "$status"

#!/usr/bin/env bash
# Tests scripts/check-client-copies.sh on changed copies of the two files in a temporary folder.
#
#   bash scripts/test-check-client-copies.sh
set -euo pipefail

cd "$(dirname "$0")/.."

SEARCH="services/search-service/src/main/java/com/skyroute/search/adapters/out/http/RenewableHttpClient.java"
IGNAV="providers/provider-ignav/src/main/java/com/skyroute/ignav/adapters/out/http/RenewableHttpClient.java"
FAILURES=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT
mkdir -p "$WORK_DIR/scripts" "$WORK_DIR/$(dirname "$SEARCH")" "$WORK_DIR/$(dirname "$IGNAV")"
cp scripts/check-client-copies.sh "$WORK_DIR/scripts/"

# expect <passes|stops> <case> [<file to change> <sed expression>]...
expect() {
  local wanted="$1" name="$2" result=stops
  shift 2
  cp "$SEARCH" "$WORK_DIR/$SEARCH"
  cp "$IGNAV" "$WORK_DIR/$IGNAV"
  while [ "$#" -gt 0 ]; do
    sed "$2" "$1" >"$WORK_DIR/$1"
    if cmp -s "$1" "$WORK_DIR/$1"; then
      printf 'FAIL  %s: the test changed nothing in %s\n' "$name" "$1" >&2
      FAILURES=$((FAILURES + 1))
      return 0
    fi
    shift 2
  done
  if bash "$WORK_DIR/scripts/check-client-copies.sh" >/dev/null 2>&1; then result=passes; fi
  if [ "$result" = "$wanted" ]; then
    printf 'PASS  %s: it %s\n' "$name" "$result"
  else
    printf 'FAIL  %s: it %s\n' "$name" "$result" >&2
    FAILURES=$((FAILURES + 1))
  fi
}

CODE='s/retired\.add(current);/retired.addFirst(current);/'
expect passes "the files as they are"
expect passes "the same change in both"             "$SEARCH" "$CODE" "$IGNAV" "$CODE"
expect passes "Windows line ends in one"            "$IGNAV" 's/$/\r/'
expect stops  "code changed in search-service only" "$SEARCH" "$CODE"
expect stops  "code changed in provider-ignav only" "$IGNAV" "$CODE"
expect stops  "a line removed from one"             "$IGNAV" '/retired\.removeIf/d'
expect stops  "a line added at the end of one"      "$SEARCH" '$a // more'
expect stops  "another comment changed in one"      "$IGNAV" 's/filled the heap/used much memory/'
expect stops  "first line naming another file"      "$SEARCH" '1s/provider-ignav/provider-other/'
expect stops  "first line removed from both"        "$SEARCH" '1d' "$IGNAV" '1d'
expect stops  "another package"                     "$IGNAV" 's/^package .*/package com.skyroute.other;/'
expect stops  "one file empty"                      "$IGNAV" 'd'

if [ "$FAILURES" -gt 0 ]; then
  printf 'test-check-client-copies.sh: %d case(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'test-check-client-copies.sh: all cases passed\n'

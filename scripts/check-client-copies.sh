#!/usr/bin/env bash
# Checks that the two copies of RenewableHttpClient.java are still the same class. Services share no code (ADR 0004), so
# search-service and provider-ignav each have their own copy, and a fix to one must reach the other.
#
#   bash scripts/check-client-copies.sh
#
# Only two lines may differ, and each must be exactly as expected: the first line, which names the other copy, and the
# package. Exits non-zero on any other difference and prints it. It needs no Docker.
set -euo pipefail

cd "$(dirname "$0")/.."

SEARCH="services/search-service/src/main/java/com/skyroute/search/adapters/out/http/RenewableHttpClient.java"
IGNAV="providers/provider-ignav/src/main/java/com/skyroute/ignav/adapters/out/http/RenewableHttpClient.java"

# without_own_lines <file> <the other copy> <package>: prints the file with its own two lines made neutral.
without_own_lines() {
  if [ ! -f "$1" ]; then
    printf 'FAIL  %s is missing\n' "$1" >&2
    return 1
  fi
  tr -d '\r' <"$1" | awk -v file="$1" -v first="// Same class as $2" -v package="package $3;" '
    NR == 1 && $0 == first { print "// Same class as the other copy"; named = 1; next }
    $0 == package { print "package of the service;"; packaged = 1; next }
    { print }
    END {
      if (!named) { printf "FAIL  the first line of %s must be: %s\n", file, first >"/dev/stderr" }
      if (!packaged) { printf "FAIL  %s must have the line: %s\n", file, package >"/dev/stderr" }
      exit !(named && packaged)
    }'
}

search_text="$(without_own_lines "$SEARCH" "$IGNAV" com.skyroute.search.adapters.out.http)" || exit 1
ignav_text="$(without_own_lines "$IGNAV" "$SEARCH" com.skyroute.ignav.adapters.out.http)" || exit 1

if ! diff -u --label "$SEARCH" --label "$IGNAV" <(printf '%s\n' "$search_text") <(printf '%s\n' "$ignav_text") >&2; then
  printf 'FAIL  the two copies of RenewableHttpClient.java differ: make the same change in both (ADR 0004)\n' >&2
  exit 1
fi
printf 'PASS  the two copies of RenewableHttpClient.java are the same\n'

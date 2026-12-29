#!/usr/bin/env bash
# Tests scripts/check-copied-files.sh on the real files, copied to a temporary folder and changed there.
#
#   bash scripts/test-check-copied-files.sh
set -euo pipefail

cd "$(dirname "$0")/.."

LIST="scripts/copied-files.txt"
SONAR="sonar-project.properties"
FAILURES=0
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

pairs() { tr -d '\r' <"$LIST" | grep -v -E '^ *(#|$)'; }

# put <file>: copies a real file to the temporary folder.
put() {
  mkdir -p "$WORK_DIR/$(dirname "$1")"
  cp "$1" "$WORK_DIR/$1"
}

# expect <passes|stops> <case> [<file to change> <sed expression>]...
expect() {
  local wanted="$1" name="$2" result=stops original copy
  shift 2
  put scripts/check-copied-files.sh
  put "$LIST"
  put "$SONAR"
  while read -r original copy; do put "$original"; put "$copy"; done < <(pairs)
  while [ "$#" -gt 0 ]; do
    cp "$WORK_DIR/$1" "$WORK_DIR/before"
    sed "$2" "$WORK_DIR/before" >"$WORK_DIR/$1"
    if cmp -s "$WORK_DIR/before" "$WORK_DIR/$1"; then
      printf 'FAIL  %s: the test changed nothing in %s\n' "$name" "$1" >&2
      FAILURES=$((FAILURES + 1))
      return 0
    fi
    shift 2
  done
  if bash "$WORK_DIR/scripts/check-copied-files.sh" >/dev/null 2>&1; then result=passes; fi
  if [ "$result" = "$wanted" ]; then
    printf 'PASS  %s: it %s\n' "$name" "$result"
  else
    printf 'FAIL  %s: it %s\n' "$name" "$result" >&2
    FAILURES=$((FAILURES + 1))
  fi
}

expect passes "the files as they are"

# Each pair of the list.
while read -r original copy <&3; do
  class="$(basename "$copy" .java)"
  code="s/^final class $class /class $class /"
  expect passes "$class, the same change in both"       "$original" "$code" "$copy" "$code"
  expect passes "$class, Windows line ends in one"      "$copy" 's/$/\r/'
  expect stops  "$class, code changed in the original"  "$original" "$code"
  expect stops  "$class, code changed in the copy"      "$copy" "$code"
  expect stops  "$class, a line removed from the copy"  "$copy" '/^import java.io.IOException;/d'
  expect stops  "$class, a line added to the original"  "$original" '$a // more'
  expect stops  "$class, another comment in the copy"   "$copy" 's/^\/\*\*/\/** More./;s/^ \* /&More. /'
  expect stops  "$class, first line names another file" "$original" '1s/provider-ignav/provider-other/'
  expect stops  "$class, first line removed from both"  "$original" '1d' "$copy" '1d'
  expect stops  "$class, another package"               "$copy" 's/^package .*/package com.skyroute.other;/'
  expect stops  "$class, the copy is empty"             "$copy" 'd'
  expect stops  "$class, in the list and not in Sonar"  "$SONAR" "/^ .*$class\.java/d"
  expect stops  "$class, in Sonar and not in the list"  "$LIST" "/$class\.java/d"
done 3< <(pairs)

# The list and the setting of Sonar as a whole.
first_copy="$(pairs | head -n 1 | cut -d ' ' -f 2)"
first_original="$(pairs | head -n 1 | cut -d ' ' -f 1)"
expect passes "no pair and nothing in Sonar"            "$LIST" '/^[^#]/d' "$SONAR" '/^sonar\.cpd/,/[^\\]$/d'
expect stops  "Sonar without the setting"               "$SONAR" '/^sonar\.cpd/,/[^\\]$/d'
expect stops  "Sonar skips a whole folder as well"      "$SONAR" 's/^sonar\.cpd\.exclusions=/&providers\/**,/'
expect stops  "Sonar skips the original, not the copy"  "$SONAR" "s#$first_copy#$first_original#"
expect stops  "a second setting further down"           "$SONAR" '$a sonar.cpd.exclusions=scripts/verify.sh'
expect stops  "a line of the list with one file"        "$LIST" '$a services/One.java'
expect stops  "a line of the list with three files"     "$LIST" "\$a $first_original $first_copy services/One.java"
expect stops  "a pair whose files do not exist"         "$LIST" '$a services/src/main/java/a/One.java providers/src/main/java/b/One.java' \
  "$SONAR" 's/^sonar\.cpd\.exclusions=/&providers\/src\/main\/java\/b\/One.java,/'

if [ "$FAILURES" -gt 0 ]; then
  printf 'test-check-copied-files.sh: %d case(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'test-check-copied-files.sh: all cases passed\n'

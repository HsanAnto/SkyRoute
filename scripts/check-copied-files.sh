#!/usr/bin/env bash
# Checks the Java files that are copied on purpose between services (ADR 0004), listed in scripts/copied-files.txt.
#
#   bash scripts/check-copied-files.sh
#
# - The two files of each pair are the same. Only two lines may differ, and each must be exactly as expected: the first
#   line, which names the other file, and the package.
# - SonarCloud's check for copied code (sonar.cpd.exclusions in sonar-project.properties) skips the copy of each pair and
#   nothing else.
#
# It prints every problem, and exits non-zero when there is one. It needs no Docker.
set -euo pipefail

cd "$(dirname "$0")/.."

LIST="scripts/copied-files.txt"
SONAR="sonar-project.properties"
FAILURES=0

pass() { printf 'PASS  %s\n' "$*"; }
fail() {
  printf 'FAIL  %s\n' "$*" >&2
  FAILURES=$((FAILURES + 1))
}

# The package of a Java file, from its path.
package_of() { dirname "${1#*/java/}" | tr / .; }

# without_own_lines <file> <the other file>: prints the file with its own two lines made neutral.
without_own_lines() {
  tr -d '\r' <"$1" | awk -v file="$1" -v first="// Same class as $2" -v package="package $(package_of "$1");" '
    NR == 1 && $0 == first { print "// Same class as the other file"; named = 1; next }
    $0 == package { print "package of the service;"; packaged = 1; next }
    { print }
    END {
      if (!named) { printf "      the first line of %s must be: %s\n", file, first >"/dev/stderr" }
      if (!packaged) { printf "      %s must have the line: %s\n", file, package >"/dev/stderr" }
      exit !(named && packaged)
    }'
}

# same_class <original> <copy>: prints what is wrong, if anything.
same_class() {
  local original copy file
  for file in "$1" "$2"; do
    if [ ! -f "$file" ]; then
      printf '      %s is missing\n' "$file" >&2
      return 1
    fi
  done
  original="$(without_own_lines "$1" "$2")" || return 1
  copy="$(without_own_lines "$2" "$1")" || return 1
  diff -u --label "$1" --label "$2" <(printf '%s\n' "$original") <(printf '%s\n' "$copy") >&2
}

# The files that SonarCloud's check for copied code skips, one on each line. The value may go on over several lines.
excluded_files() {
  tr -d '\r' <"$SONAR" | awk '
    /^[ \t]*[#!]/ && !more { next }
    {
      line = $0
      continues = sub(/\\$/, "", line)
      value = more ? value line : line
      more = continues
      if (!more && value ~ /^[ \t]*sonar\.cpd\.exclusions[ \t]*[=:]/) {
        sub(/^[^=:]*[=:]/, "", value)
        count = split(value, files, ",")
        for (i = 1; i <= count; i++) { gsub(/[ \t]/, "", files[i]); if (files[i] != "") print files[i] }
      }
    }' | sort -u
}

for file in "$LIST" "$SONAR"; do
  if [ ! -f "$file" ]; then
    fail "$file is missing"
    exit 1
  fi
done

copies=""
while read -r original copy more; do
  case "$original" in '' | '#'*) continue ;; esac
  if [ -z "$copy" ] || [ -n "$more" ]; then
    fail "a line of $LIST does not have exactly two files: $original $copy $more"
    continue
  fi
  copies="$copies$copy"$'\n'
  if same_class "$original" "$copy"; then
    pass "$(basename "$copy") is the same in both services"
  else
    fail "$(basename "$copy") is not the same in both services: make the same change in both files (ADR 0004)"
  fi
done < <(tr -d '\r' <"$LIST"; printf '\n')

copies="$(printf '%s' "$copies" | sort -u)"
excluded="$(excluded_files)"
while read -r file; do
  if [ -n "$file" ]; then fail "$file is in sonar.cpd.exclusions, but is not a copy in $LIST"; fi
done < <(comm -13 <(printf '%s\n' "$copies") <(printf '%s\n' "$excluded"))
while read -r file; do
  if [ -n "$file" ]; then fail "$file is a copy in $LIST, but is not in sonar.cpd.exclusions"; fi
done < <(comm -23 <(printf '%s\n' "$copies") <(printf '%s\n' "$excluded"))

if [ "$FAILURES" -gt 0 ]; then
  printf 'check-copied-files.sh: %d problem(s)\n' "$FAILURES" >&2
  exit 1
fi
pass "sonar.cpd.exclusions has the same copies as $LIST"

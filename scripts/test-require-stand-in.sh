#!/usr/bin/env bash
# Tests scripts/require-stand-in.sh with invented settings. "docker" is a function here, so no container is needed and
# none is touched.
#
#   bash scripts/test-require-stand-in.sh
set -euo pipefail

cd "$(dirname "$0")/.."
# shellcheck source=scripts/require-stand-in.sh
. scripts/require-stand-in.sh

KEY_MARKER="invented-key-that-must-never-be-printed"
FAILURES=0
CALLS="$(mktemp)"
trap 'rm -f "$CALLS"' EXIT

# What the replaced docker answers. An empty SETTING leaves the line out; the word "fail" makes the command fail.
SETTING=""
STATE=""
CONTAINER=""

docker() {
  printf '%s\n' "$*" >>"$CALLS"
  case " $* " in
    *" config "*)
      [ "$SETTING" != "fail" ] || return 1
      printf 'services:\n  provider-ignav:\n    environment:\n      IGNAV_API_KEY: %s\n' "$KEY_MARKER"
      [ -z "$SETTING" ] || printf '      IGNAV_REAL_API: %s\n' "$SETTING"
      printf '      SPRING_PROFILES_ACTIVE: local\n'
      ;;
    *" ps "*)
      [ "$STATE" != "fail" ] || return 1
      [ -z "$STATE" ] || printf '%s\n' "$STATE"
      ;;
    *" exec "*)
      [ "$CONTAINER" != "fail" ] || { printf '%s\n' "$KEY_MARKER" >&2; return 1; }
      printf '%s\n' "$CONTAINER"
      ;;
    *)
      printf 'unexpected docker command: %s\n' "$*" >&2
      return 1
      ;;
  esac
}

# expect <passes|stops> <case> <IGNAV_REAL_API line> <state of the adapter> <value in its container>
expect() {
  local wanted="$1" name="$2" output result=stops exported
  SETTING="$3" STATE="$4" CONTAINER="$5"
  : >"$CALLS"
  unset IGNAV_REAL_API
  # The value exported by the function is printed last, inside the same subshell.
  if output="$(require_stand_in 2>&1 && printf 'exported=%s' "${IGNAV_REAL_API:-}")"; then result=passes; fi
  exported="$(printf '%s' "$output" | sed -n 's/^exported=//p')"
  if [ "$result" != "$wanted" ]; then
    printf 'FAIL  %s: it %s\n' "$name" "$result" >&2
  elif printf '%s' "$output" | grep -q "$KEY_MARKER"; then
    printf 'FAIL  %s: the key was printed\n' "$name" >&2
  elif [ "$result" = "passes" ] && [ "$exported" != "false" ]; then
    printf 'FAIL  %s: IGNAV_REAL_API=false was not exported\n' "$name" >&2
  elif [ "$result" = "stops" ] && ! printf '%s' "$output" | grep -q 'IGNAV_REAL_API=false in infra/docker-compose/.env'; then
    printf 'FAIL  %s: it does not say how to go back\n' "$name" >&2
  elif grep -q -E ' (up|start|stop|restart|run|rm|down)( |$)' "$CALLS"; then
    printf 'FAIL  %s: it changed the stack\n' "$name" >&2
  else
    printf 'PASS  %s: it %s\n' "$name" "$result"
    return 0
  fi
  FAILURES=$((FAILURES + 1))
}

expect passes "off, adapter not created"             '"false"' ""         ""
expect passes "off, adapter stopped"                 '"false"' exited     ""
expect passes "off, adapter running with it off"     '"false"' running    "false"
expect passes "off, written without quotes"          'false'   ""         ""
expect stops  "on"                                   '"true"'  ""         ""
expect stops  "on in capitals"                       '"TRUE"'  ""         ""
expect stops  "off in capitals, which is not exact"  '"FALSE"' ""         ""
expect stops  "with a space after it"                '"false "' ""        ""
expect stops  "empty"                                '""'      ""         ""
expect stops  "missing in the settings"              ''        ""         ""
expect stops  "settings that cannot be read"         fail      ""         ""
expect stops  "Docker not answering"                 '"false"' fail       ""
expect stops  "off, but the running adapter has it on" '"false"' running  "true"
expect stops  "off, but the running adapter has none"  '"false"' running  ""
expect stops  "adapter running and not readable"     '"false"' running    fail
expect stops  "adapter restarting after a refused start" '"false"' restarting fail

if [ "$FAILURES" -gt 0 ]; then
  printf 'test-require-stand-in.sh: %d case(s) failed\n' "$FAILURES" >&2
  exit 1
fi
printf 'test-require-stand-in.sh: all cases passed\n'

#!/usr/bin/env bash
# The mode check: every script or test that searches on the local stack calls it before anything else, so that a check
# never spends the free Ignav allowance. It is a library:
#
#   . scripts/require-stand-in.sh
#   require_stand_in || exit 1
#
# It reads IGNAV_REAL_API in the resolved Compose settings and, when the adapter runs, in its container. Unless every
# value can be read and is exactly "false", it says how to go back and fails; nothing was started, stopped or asked.
# After it passes, IGNAV_REAL_API=false is exported, and the shell wins over .env in Compose, so an edit of .env during
# the run cannot turn real calls on.
#
# The resolved settings include the Ignav key. Only the lines of IGNAV_REAL_API leave the pipe; the rest is never
# printed, kept in a variable or written to a file.
#
# scripts/test-require-stand-in.sh tests it.

STAND_IN_COMPOSE_FILE="${STAND_IN_COMPOSE_FILE:-infra/docker-compose/docker-compose.yml}"

stand_in_compose() { docker compose -f "$STAND_IN_COMPOSE_FILE" --profile apps "$@"; }

# Prints each value of IGNAV_REAL_API in the Compose settings between brackets, one per line.
stand_in_settings() {
  stand_in_compose config 2>/dev/null | tr -d '\r' \
    | sed -n -E 's/^ +IGNAV_REAL_API: *"?([^"]*)"?$/[\1]/p'
}

stand_in_refuse() {
  cat >&2 <<EOF
STOPPED  $1

This script searches on the local stack, and with real Ignav calls on each search or link would use the free allowance.
Nothing was started, stopped or asked. To go back to the stand-in:

  1. Set IGNAV_REAL_API=false in infra/docker-compose/.env (and unset it in this shell).
  2. docker compose -f $STAND_IN_COMPOSE_FILE --profile apps up -d provider-ignav
  3. Clear the stored results: the command is in services/search-service/README.md.
EOF
  return 1
}

require_stand_in() {
  local settings value states running
  settings="$(stand_in_settings)" || settings=""
  if [ -z "$settings" ]; then
    stand_in_refuse "The Compose settings do not say whether real Ignav calls are on."
    return 1
  fi
  while IFS= read -r value; do
    if [ "$value" != "[false]" ]; then
      stand_in_refuse "Real Ignav calls are not off in the Compose settings: IGNAV_REAL_API is not exactly false."
      return 1
    fi
  done <<<"$settings"

  # An adapter that is running or restarting has its own copy of the setting, from when it was created.
  if ! states="$(stand_in_compose ps --all --format '{{.State}}' provider-ignav 2>/dev/null)"; then
    stand_in_refuse "Docker does not say whether the Ignav adapter is running."
    return 1
  fi
  states="$(printf '%s' "$states" | tr -d '\r' | grep -v -E '^(exited|created|dead|)$' || true)"
  if [ -n "$states" ]; then
    if ! running="$(stand_in_compose exec -T provider-ignav printenv IGNAV_REAL_API 2>/dev/null </dev/null)"; then
      stand_in_refuse "The Ignav adapter is running, but its IGNAV_REAL_API cannot be read."
      return 1
    fi
    if [ "$(printf '%s' "$running" | tr -d '\r')" != "false" ]; then
      stand_in_refuse "The running Ignav adapter was started with real calls on."
      return 1
    fi
  fi

  export IGNAV_REAL_API=false
  printf 'PASS  real Ignav calls are off\n'
}

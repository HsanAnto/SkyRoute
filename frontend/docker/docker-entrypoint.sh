#!/bin/sh
# Writes the runtime configuration of the frontend from environment variables, then starts nginx.
#   API_BASE_URL     origin of api-gateway as the browser sees it (default http://localhost:8080)
#   OTLP_TRACES_URL  OTLP HTTP traces endpoint of the Collector as the browser sees it
#                    (default http://localhost:4318/v1/traces)
# Only plain http(s) URLs without quotes, backslashes or spaces are accepted, so the JSON stays well formed.
set -eu

API_BASE_URL="${API_BASE_URL:-http://localhost:8080}"
OTLP_TRACES_URL="${OTLP_TRACES_URL:-http://localhost:4318/v1/traces}"

check_url() {
  case "$2" in
    http://*|https://*) ;;
    *) echo "skyroute-entrypoint: $1 must be an http or https URL" >&2; exit 1 ;;
  esac
  case "$2" in
    *\"*|*\\*|*" "*|*"<"*|*">"*) echo "skyroute-entrypoint: $1 contains a character that is not allowed" >&2; exit 1 ;;
  esac
}

check_url API_BASE_URL "$API_BASE_URL"
check_url OTLP_TRACES_URL "$OTLP_TRACES_URL"

mkdir -p /tmp/skyroute
printf '{\n  "apiBaseUrl": "%s",\n  "otlpTracesUrl": "%s"\n}\n' "$API_BASE_URL" "$OTLP_TRACES_URL" > /tmp/skyroute/config.json

exec "$@"

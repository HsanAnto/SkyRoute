#!/bin/sh
# Writes the runtime configuration of the frontend from environment variables, then starts nginx.
#   API_BASE_URL     origin of api-gateway as the browser sees it (default http://localhost:8080)
#   OTLP_TRACES_URL  OTLP HTTP traces endpoint of the Collector as the browser sees it
#                    (default http://localhost:4318/v1/traces)
# Two files come from them, so they cannot disagree: config.json for the pages, and headers.conf with the content
# policy for nginx, which allows calls to these two origins and no other.
#
# Because headers.conf is part of the nginx settings, an address is accepted only when it is made of the characters
# below: http or https, a host of letters, digits, dots and hyphens, an optional port, and an optional path of letters,
# digits, "/", ".", "_" and "-". Any other value stops the container with the name of the setting, not its value.
set -eu
export LC_ALL=C

API_BASE_URL="${API_BASE_URL:-http://localhost:8080}"
OTLP_TRACES_URL="${OTLP_TRACES_URL:-http://localhost:4318/v1/traces}"

refuse() {
  echo "skyroute-entrypoint: $1 is not an accepted address: http or https, a host, an optional port and an optional" \
    "path, made of letters, digits and . _ - only" >&2
  exit 1
}

check_url() {
  # Every character first, line ends included: grep below looks at one line at a time.
  case "$2" in
    *[!A-Za-z0-9:/._-]*) refuse "$1" ;;
  esac
  printf '%s\n' "$2" | grep -Eq '^https?://[A-Za-z0-9.-]+(:[0-9]{1,5})?(/[A-Za-z0-9/._-]*)?$' || refuse "$1"
}

origin() { printf '%s\n' "$1" | sed -E 's#^(https?://[^/]+).*$#\1#'; }

check_url API_BASE_URL "$API_BASE_URL"
check_url OTLP_TRACES_URL "$OTLP_TRACES_URL"

mkdir -p /tmp/skyroute
printf '{\n  "apiBaseUrl": "%s",\n  "otlpTracesUrl": "%s"\n}\n' "$API_BASE_URL" "$OTLP_TRACES_URL" \
  > /tmp/skyroute/config.json

# Angular Material adds styles inside the page, so they are allowed; scripts inside the page are not.
cat > /tmp/skyroute/headers.conf <<HEADERS
add_header Content-Security-Policy "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; connect-src 'self' $(origin "$API_BASE_URL") $(origin "$OTLP_TRACES_URL"); base-uri 'self'; form-action 'none'; frame-ancestors 'none'" always;
add_header X-Content-Type-Options nosniff always;
add_header Referrer-Policy no-referrer always;
add_header X-Frame-Options DENY always;
HEADERS

exec "$@"

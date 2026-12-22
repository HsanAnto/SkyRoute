#!/usr/bin/env bash
# Checks the finished frontend image: security headers, content policy, compression, cache rules, answers for missing
# files, the redirect from 127.0.0.1:4200, and the addresses that stop the container (NFR1.7, NFR9.1 to NFR9.4).
#
#   bash frontend/scripts/check-container.sh <image>
#
# Every container it starts listens on a free port of 127.0.0.1 and is removed at the end; it needs no other container.
set -uo pipefail
# Git Bash on Windows would rewrite values that look like paths.
export MSYS_NO_PATHCONV=1

IMAGE="${1:?usage: check-container.sh <image>}"
FAILED=0
CONTAINERS=()
trap 'if [ "${#CONTAINERS[@]}" -gt 0 ]; then docker rm -f "${CONTAINERS[@]}" >/dev/null 2>&1; fi' EXIT

pass() { printf 'PASS  %s\n' "$1"; }
fail() { printf 'FAIL  %s\n' "$1" >&2; FAILED=1; }
expect() { if [ "$2" = "$3" ]; then pass "$1"; else fail "$1: expected '$3', got '$2'"; fi; }

# start [docker run options]: starts the image and sets BASE to its address.
start() {
  local id port
  id="$(docker run -d --memory 64m -p 127.0.0.1::8080 "$@" "$IMAGE")" || { fail "the container does not start"; exit 1; }
  CONTAINERS+=("$id")
  CONTAINER="$id"
  port="$(docker port "$id" 8080/tcp | tr -d '\r' | sed -n '1s/.*://p')"
  BASE="http://127.0.0.1:$port"
  for _ in $(seq 1 50); do
    curl -fsS -o /dev/null "$BASE/" 2>/dev/null && return 0
    sleep 0.2
  done
  fail "the container does not answer on $BASE"
  docker logs "$id" >&2
  exit 1
}

headers() { curl -sS -o /dev/null -D - "$@" | tr -d '\r'; }
# values <headers> <name>: the value of each header with this name, one per line.
values() { printf '%s\n' "$1" | sed -n "s/^$2: //Ip"; }
status() { printf '%s\n' "$1" | sed -n '1s/^[^ ]* \([0-9]*\).*/\1/p'; }

policy() {
  printf "default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self'; font-src 'self'; "
  printf "connect-src 'self' %s %s; base-uri 'self'; form-action 'none'; frame-ancestors 'none'" "$1" "$2"
}

# secured <path> <policy>: the four headers, each exactly once and with its whole value.
secured() {
  local got wrong=""
  got="$(headers "$BASE$1")"
  [ "$(values "$got" Content-Security-Policy)" = "$2" ] || wrong="$wrong Content-Security-Policy"
  [ "$(values "$got" X-Content-Type-Options)" = "nosniff" ] || wrong="$wrong X-Content-Type-Options"
  [ "$(values "$got" Referrer-Policy)" = "no-referrer" ] || wrong="$wrong Referrer-Policy"
  [ "$(values "$got" X-Frame-Options)" = "DENY" ] || wrong="$wrong X-Frame-Options"
  if [ -z "$wrong" ]; then pass "$1 has the four security headers, once"; else fail "$1: wrong or missing:$wrong"; fi
}

cached() {
  local got
  got="$(headers "$BASE$1")"
  expect "$1 answers $2 with '$3'" "$(status "$got") $(values "$got" Cache-Control)" "$2 $3"
}

# ---------------------------------------------------------------- default addresses
start
FILES="$(docker exec "$CONTAINER" find /usr/share/nginx/html -type f | tr -d '\r' | sed 's#^/usr/share/nginx/html##' | sort)"
HASHED="$(printf '%s\n' "$FILES" | grep -E '\.(js|css|woff2)$')"
SCRIPT="$(printf '%s\n' "$HASHED" | grep -E '^/main-.*\.js$' | head -n 1)"
STYLE="$(printf '%s\n' "$HASHED" | grep -E '\.css$' | head -n 1)"
FONT="$(printf '%s\n' "$HASHED" | grep -E '\.woff2$' | head -n 1)"
if [ -z "$SCRIPT" ] || [ -z "$STYLE" ] || [ -z "$FONT" ]; then
  fail "the image has no main script, style or font"
  exit 1
fi

DEFAULT_POLICY="$(policy http://localhost:8080 http://localhost:4318)"
for path in / '/results?from=BOG' "$SCRIPT" /config.json /missing.js; do secured "$path" "$DEFAULT_POLICY"; done

YEAR='public, max-age=31536000, immutable'
for path in $HASHED; do cached "$path" 200 "$YEAR"; done
for path in / /index.html /results '/results?from=BOG' /favicon.ico /licenses/README.txt; do cached "$path" 200 no-cache; done
cached /config.json 200 no-store
for extension in js css woff2 png ico; do
  cached "/missing.$extension" 404 no-store
  cached "/missing-ABCD1234.$extension" 404 no-store
done

# The browser sends the host with the port that Compose publishes. A redirect that a browser stored would outlive it.
for path in / '/results?from=BOG&to=MAD' /config.json; do
  moved="$(headers -H 'Host: 127.0.0.1:4200' "$BASE$path")"
  expect "$path on 127.0.0.1:4200 goes to localhost:4200" \
    "$(status "$moved") $(values "$moved" Location) $(values "$moved" Cache-Control)" \
    "302 http://localhost:4200$path no-store"
done
for host in localhost:4200 127.0.0.1:8080; do
  expect "$host is not redirected" "$(status "$(headers -H "Host: $host" "$BASE/")")" 200
done

for path in "$SCRIPT" "$STYLE"; do
  expect "$path is compressed" "$(values "$(headers -H 'Accept-Encoding: gzip' "$BASE$path")" Content-Encoding)" gzip
done
expect "$FONT is not compressed again" "$(values "$(headers -H 'Accept-Encoding: gzip' "$BASE$FONT")" Content-Encoding)" ""

# ---------------------------------------------------------------- other valid addresses
start -e API_BASE_URL=https://api.example.com/base_1 -e OTLP_TRACES_URL=http://collector-1.example.com:4319/v1/traces
secured / "$(policy https://api.example.com http://collector-1.example.com:4319)"
expect "config.json has the same two addresses" "$(curl -sS "$BASE/config.json" | tr -d ' \r\n')" \
  '{"apiBaseUrl":"https://api.example.com/base_1","otlpTracesUrl":"http://collector-1.example.com:4319/v1/traces"}'

# ---------------------------------------------------------------- refused addresses
# refused <setting> <value>: the container ends with an error that names the setting and does not repeat the value.
refused() {
  local output code shown
  shown="$(printf '%q' "$2")"
  output="$(timeout 20 docker run --rm -e "$1=$2" "$IMAGE" 2>&1)"
  code=$?
  if [ "$code" -ne 1 ]; then
    fail "$1=$shown: expected exit code 1, got $code"
  elif ! printf '%s' "$output" | grep -q "$1 is not an accepted address"; then
    fail "$1=$shown: the message does not name the setting"
  elif printf '%s' "$output" | grep -qF 'refused-value'; then
    fail "$1=$shown: the message repeats the value"
  else
    pass "$1=$shown stops the container"
  fi
}
for value in \
  'ftp://refused-value.example' \
  'refused-value.example' \
  'http://' \
  'http://user@refused-value.example' \
  'http://refused-value.example:port' \
  'http://refused-value.example/a b' \
  'http://refused-value.example/a?b=c' \
  'http://refused-value.example/a#b' \
  'http://refused-value.example/%2e' \
  "http://refused-value.example/'" \
  'http://refused-value.example/"' \
  'http://refused-value.example; script-src *' \
  'http://refused-value.example/$host' \
  'http://refused-value.example/{}' \
  $'http://localhost:8080\nrefused-value'; do
  refused API_BASE_URL "$value"
done
refused OTLP_TRACES_URL 'http://refused-value.example:4318/v1/traces;'

if [ "$FAILED" -ne 0 ]; then
  echo "The container check failed." >&2
  exit 1
fi
echo "The container check passed."

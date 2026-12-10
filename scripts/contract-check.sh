#!/usr/bin/env bash
# Build a service, start it on a free port, replay every contracts/<service>/NN-*.request.json
# with curl and diff the response against the matching NN-*.response.json golden file.
# Exits non-zero on any difference.
#
# Usage:         scripts/contract-check.sh <service>
# Re-record:     RECORD=1 scripts/contract-check.sh <service>   (then review `git diff contracts/`)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SERVICE="${1:?usage: contract-check.sh <service>}"
CONTRACTS="$ROOT/contracts/$SERVICE"
RECORD="${RECORD:-0}"

[ -d "$CONTRACTS" ] || { echo "no contracts for '$SERVICE' in $CONTRACTS" >&2; exit 2; }
for tool in jq curl python3; do
  command -v "$tool" >/dev/null || { echo "$tool is required" >&2; exit 2; }
done
[ "$(echo '1.10' | jq -c .)" = "1.10" ] || { echo "jq >= 1.7 is required (number literals must be preserved)" >&2; exit 2; }

WORK="$(mktemp -d)"
PIDS=""
cleanup() {
  for pid in $PIDS; do kill "$pid" 2>/dev/null || true; done
  wait 2>/dev/null || true
  rm -rf "$WORK"
}
trap cleanup EXIT
trap 'exit 130' INT TERM

free_port() {
  python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1])'
}

java_version_of() {
  sed -n 's:.*<java.version>\(.*\)</java.version>.*:\1:p' "$ROOT/$1/pom.xml" | head -1
}

build() {
  echo "==> building $1 (JDK $(java_version_of "$1"))"
  "$ROOT/scripts/with-jdk.sh" "$(java_version_of "$1")" "$ROOT/$1/mvnw" -B -q -f "$ROOT/$1/pom.xml" -DskipTests package
}

# start <service> <port> [extra spring args...]
start() {
  local svc="$1" port="$2" pid code i=0
  shift 2
  "$ROOT/scripts/with-jdk.sh" "$(java_version_of "$svc")" \
    java -jar "$ROOT/$svc/target/$svc.jar" --server.port="$port" "$@" >"$WORK/$svc.log" 2>&1 &
  pid=$!
  PIDS="$PIDS $pid"
  while [ "$i" -lt 120 ]; do
    if ! kill -0 "$pid" 2>/dev/null; then
      echo "$svc exited during startup:" >&2; tail -40 "$WORK/$svc.log" >&2; exit 1
    fi
    code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$port/" || true)"
    if [ "$code" != "000" ]; then echo "==> $svc listening on :$port"; return 0; fi
    sleep 1; i=$((i + 1))
  done
  echo "$svc did not start within 120s:" >&2; tail -40 "$WORK/$svc.log" >&2; exit 1
}

AUTH_USER=""; AUTH_PASSWORD=""; DEPENDS_ON=""; DEPENDS_ON_URL_PROPERTY=""
if [ -f "$CONTRACTS/contract.env" ]; then . "$CONTRACTS/contract.env"; fi

# Services read their secrets from the environment (no defaults in application.yml). Use an exported
# value first, then the gitignored .env, and stop early if a service under test still lacks one.
if [ -z "${ACCOUNT_SERVICE_PASSWORD:-}" ] && [ -f "$ROOT/.env" ]; then
  set -a; . "$ROOT/.env"; set +a
fi
for svc in $DEPENDS_ON $SERVICE; do
  if grep -q 'ACCOUNT_SERVICE_PASSWORD' "$ROOT/$svc/src/main/resources/application.yml" \
      && [ -z "${ACCOUNT_SERVICE_PASSWORD:-}" ]; then
    echo "$svc needs ACCOUNT_SERVICE_PASSWORD: run 'make .env' or export it (see .env.example)" >&2
    exit 2
  fi
done
export ACCOUNT_SERVICE_PASSWORD="${ACCOUNT_SERVICE_PASSWORD:-}"

EXTRA=""
if [ -n "$DEPENDS_ON" ]; then
  build "$DEPENDS_ON"
  dep_port="$(free_port)"
  start "$DEPENDS_ON" "$dep_port"
  EXTRA="--$DEPENDS_ON_URL_PROPERTY=http://127.0.0.1:$dep_port"
fi
build "$SERVICE"
PORT="$(free_port)"
# shellcheck disable=SC2086
start "$SERVICE" "$PORT" $EXTRA

total=0; failures=0
for req in "$CONTRACTS"/*.request.json; do
  name="$(basename "$req" .request.json)"
  golden="$CONTRACTS/$name.response.json"
  total=$((total + 1))

  args=(-sS -o "$WORK/body" -w '%{http_code}' -X "$(jq -r .method "$req")" -H 'Accept: application/json')
  if [ "$(jq -r 'if has("auth") then .auth else true end' "$req")" = "true" ] && [ -n "$AUTH_USER" ]; then
    args+=(-u "$AUTH_USER:$AUTH_PASSWORD")
  fi
  if [ "$(jq 'has("body")' "$req")" = "true" ]; then
    jq -c .body "$req" > "$WORK/request-body"
    args+=(-H 'Content-Type: application/json' --data-binary "@$WORK/request-body")
  fi
  status="$(curl "${args[@]}" "http://127.0.0.1:$PORT$(jq -r .path "$req")")" || status=000

  if [ ! -s "$WORK/body" ]; then
    jq -n --argjson s "$status" '{status: $s, body: null}' > "$WORK/actual.json"
  elif jq . "$WORK/body" >/dev/null 2>&1; then
    jq -n --argjson s "$status" --slurpfile b "$WORK/body" '{status: $s, body: $b[0]}' > "$WORK/actual.json"
  else
    jq -n --argjson s "$status" --rawfile b "$WORK/body" '{status: $s, body: $b}' > "$WORK/actual.json"
  fi

  if [ "$RECORD" = "1" ]; then
    if jq -e '(.body | type) == "array" and (.body | length) > 3' "$WORK/actual.json" >/dev/null; then
      jq -r '"{\n  \"status\": \(.status),\n  \"body\": [\n" + (.body | map("    " + tojson) | join(",\n")) + "\n  ]\n}"' \
        "$WORK/actual.json" > "$golden"
    else
      jq --indent 2 . "$WORK/actual.json" > "$golden"
    fi
    echo "recorded $name (HTTP $status)"
    continue
  fi

  if [ ! -f "$golden" ]; then
    echo "FAIL $name: missing golden file $golden"; failures=$((failures + 1)); continue
  fi
  jq -S -f "$ROOT/scripts/normalize.jq" "$golden" > "$WORK/expected.norm"
  jq -S -f "$ROOT/scripts/normalize.jq" "$WORK/actual.json" > "$WORK/actual.norm"
  if diff -u -L "golden/$name" -L "actual/$name" "$WORK/expected.norm" "$WORK/actual.norm" > "$WORK/diff"; then
    echo "PASS $name"
  else
    echo "FAIL $name"; cat "$WORK/diff"; failures=$((failures + 1))
  fi
done

if [ "$RECORD" = "1" ]; then echo "recorded $total contracts for $SERVICE"; exit 0; fi
echo "==> $SERVICE: $((total - failures))/$total contracts matched"
[ "$failures" -eq 0 ]

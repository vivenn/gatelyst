#!/bin/sh
# Starts the images the way users do. Usage: test-images.sh <gateway image> <command line image>
set -eu
gateway=$1
cli=$2
cd "$(dirname "$0")/.."
folder=$(mktemp -d)
chmod 755 "$folder"
container=
trap 'test -z "$container" || docker rm -f "$container" > /dev/null; rm -rf "$folder"' EXIT

fail() {
  echo "FAILED: $1" >&2
  test -z "$container" || docker logs "$container" >&2
  exit 1
}

cp gatelyst.example.yml "$folder/gatelyst.yml"
docker run --rm -v "$folder":/work:ro "$cli" check gatelyst.yml || fail "a safe file did not pass"

echo 'routes: [{id: a, path: /admin, upstream: "https://a.example.com", auth: PUBLIC, timeout: PT1S}]' > "$folder/unsafe.yml"
code=0
docker run --rm -v "$folder":/work:ro "$cli" check unsafe.yml || code=$?
test "$code" = 1 || fail "an unsafe file ended with $code instead of 1"

container=$(docker run -d -m 512m --read-only --tmpfs /tmp --cap-drop ALL -p 127.0.0.1::8080 -p 127.0.0.1::9090 \
  -v "$folder":/config:ro -e GATELYST_JWT_JWKS_URI=https://login.example.com/keys \
  -e GATELYST_JWT_ISSUER=https://login.example.com "$gateway")
address=$(docker port "$container" 8080)
management=$(docker port "$container" 9090)

status() {
  curl -s -o /dev/null -m 5 -w '%{http_code}' "http://$1" || true
}

tries=0
until test "$(status "$management/actuator/health/readiness")" = 200; do
  tries=$((tries + 1))
  test "$tries" -lt 60 || fail "not ready after a minute"
  sleep 1
done
test "$(status "$address/nowhere")" = 404 || fail "an unknown path was not refused"
test "$(status "$address/orders/1")" = 401 || fail "a request without a login was not refused"

sleep 1
docker logs "$container" 2>&1 | docker run --rm -i "$cli" report /tmp/reports - || fail "no report from the gateway's log"
echo "Both images work"

#!/bin/sh
# Starts the gateway once, lets it warm up, and saves what the JVM learned to gatelyst.aot.
set -eu

cat > /tmp/routes.yml <<'ROUTES'
routes:
  - {id: example, path: /example, upstream: "http://127.0.0.1:1", auth: PUBLIC, timeout: PT1S}
ROUTES

java -Xmx256m -XX:AOTCacheOutput=gatelyst.aot -jar gatelyst.jar \
  --gatelyst.config-file=/tmp/routes.yml --gatelyst.warm-up=20s > /tmp/gateway.log 2>&1 &
gateway=$!

until grep -q "Warm-up finished" /tmp/gateway.log; do
  kill -0 "$gateway" || { cat /tmp/gateway.log; exit 1; }
  sleep 1
done

kill "$gateway"
wait "$gateway" || true
test -s gatelyst.aot

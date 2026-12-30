# Run the gateway

You need Java 25 and Maven.

```sh
cp gatelyst.example.yml gatelyst.yml
mvn package
java -jar gateway/target/gatelyst.jar \
  --gatelyst.jwt.jwks-uri=https://login.example.com/.well-known/jwks.json \
  --gatelyst.jwt.issuer=https://login.example.com \
  --gatelyst.jwt.audience=my-api
```

The three `jwt` settings are for routes with `auth: JWT`. Gatelyst accepts RS256 and ES256 tokens. When your login
provider changes its keys, new ones work after five seconds at most, and withdrawn ones stop working within about five
minutes.

Requests go to port 8080. The health check is at `http://localhost:9090/actuator/health`; keep port 9090
private.

No Java on your machine? Build and test with Docker:

```sh
docker run --rm -v "$PWD":/app -w /app maven:3-eclipse-temurin-25 mvn verify
```

## In Docker

```sh
docker build -t gatelyst .
docker run -p 8080:8080 -m 512m -v "$PWD":/config:ro \
  -e GATELYST_JWT_JWKS_URI=https://login.example.com/.well-known/jwks.json \
  -e GATELYST_JWT_ISSUER=https://login.example.com \
  -e GATELYST_JWT_AUDIENCE=my-api \
  gatelyst
```

The image reads `/config/gatelyst.yml`. Instead of building the images, you can use the published ones:
`ghcr.io/vivenn/gatelyst:0.1.0` and `ghcr.io/vivenn/gatelyst-cli:0.1.0`.

On Kubernetes, use `/actuator/health/readiness` on port 9090 as the readiness check: it answers 200 only after the
gateway has warmed up.

Java is slow until it has compiled the busiest code. With 2 CPUs under full load, that takes about a minute. On
machines that small, set `gatelyst.warm-up` to `20s` or more.

## Rate limits

Add a limit to a route:

```yaml
rateLimit: {requests: 100, per: PT1M}   # 100 requests a minute
```

Logged-in users are counted by the subject of their token, everyone else by address. One IPv6 `/64` network
counts as one client. A client over the limit gets a 429 with a `Retry-After` header.

Each copy of the gateway counts for itself unless you set `gatelyst.redis-uri`. If Redis stops answering, each
copy goes back to counting for itself, so requests keep flowing.

## Settings

Set these as arguments, or as environment variables such as `GATELYST_JWT_ISSUER`.

| Setting | Default | Meaning |
|---|---|---|
| `gatelyst.config-file` | `gatelyst.yml` | The routes file |
| `gatelyst.reload-interval` | `2s` | How often to look for changes |
| `gatelyst.jwt.jwks-uri` | none | Your login provider's public keys. Needed for `auth: JWT` routes |
| `gatelyst.jwt.issuer` | none | Who must have issued the token |
| `gatelyst.jwt.audience` | none | Who the token must be for. Set this in production |
| `gatelyst.trusted-proxies` | none | Address ranges of your load balancers, such as `10.0.0.0/8` |
| `gatelyst.redis-uri` | none | Redis that shares rate limits between copies, such as `redis://redis:6379` |
| `gatelyst.log-redis-uri` | none | Redis that also stores the request log, for [reports](reports.md#several-gateways-one-report) |
| `gatelyst.log-redis-max-lines` | `250000` | How many requests Redis keeps. A million need about 430 MB, or 1.1 GB if clients send very long paths |
| `gatelyst.circuit-breaker-pause` | `10s` | How long to leave a failing service alone |
| `gatelyst.warm-up` | `5s` | How long to practise before reporting ready. `0s` turns it off |

When you replace the routes file, write a new file and rename it into place, so the gateway never reads a
half-written one.

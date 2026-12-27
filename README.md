# Gatelyst: a Java API gateway that reviews its own configuration

Gatelyst is an API gateway for Java and Spring Boot microservices, built on Spring Cloud Gateway. It handles
routing, JWT authentication, rate limiting, circuit breaking, timeouts and access logs from one YAML file. The goal
is a gateway that also checks its own setup and tells you what is unsafe, with optional AI review using your own API
key.

**Early development.** Everything under "What works" works today. Metrics, the configuration checks and the AI
review are not built yet.

## What works

- Routes requests to your services from one YAML file
- Checks JWTs against your login provider's public keys, and drops withdrawn keys within about five minutes
- Refuses a route that does not say who may call it, or how long to wait
- Applies route changes without a restart, and keeps the old routes if the new file is wrong
- Limits how often each user or address may call a route, also across several copies of the gateway with Redis
- Stops calling a service that is down, and tries it again after a pause
- Cuts off slow services, and answers every error in the same JSON format
- Writes one JSON log line per request, with a trace id
- Passes the real client address to your services and drops faked ones
- Blocks paths like `/public/../private` that could slip past a login check

## Run it

You need Java 25 and Maven.

```sh
cp gatelyst.example.yml gatelyst.yml
mvn package
java -jar gateway/target/gatelyst.jar \
  --gatelyst.jwt.jwks-uri=https://login.example.com/.well-known/jwks.json \
  --gatelyst.jwt.issuer=https://login.example.com \
  --gatelyst.jwt.audience=my-api
```

Requests go to port 8080. The health check is at `http://localhost:9090/actuator/health`; keep port 9090
private.

No Java on your machine? Build and test with Docker:

```sh
docker run --rm -v "$PWD":/app -w /app maven:3-eclipse-temurin-25 mvn verify
```

### In Docker

```sh
docker build -t gatelyst .
docker run -p 8080:8080 -m 512m -v "$PWD":/config:ro \
  -e GATELYST_JWT_JWKS_URI=https://login.example.com/.well-known/jwks.json \
  -e GATELYST_JWT_ISSUER=https://login.example.com \
  -e GATELYST_JWT_AUDIENCE=my-api \
  gatelyst
```

The image reads `/config/gatelyst.yml`. On Kubernetes, use `/actuator/health/readiness` on port 9090 as the
readiness check: it answers 200 only after the gateway has warmed up.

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
| `gatelyst.circuit-breaker-pause` | `10s` | How long to leave a failing service alone |
| `gatelyst.warm-up` | `5s` | How long to practise before reporting ready. `0s` turns it off |

When you replace the routes file, write a new file and rename it into place, so the gateway never reads a
half-written one.

## Project layout

- `core`: the configuration format and its checks, with no web framework
- `gateway`: the gateway itself, built on Spring Cloud Gateway

## Contributing

Contributions are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md). Report security problems privately, as
described in [SECURITY.md](SECURITY.md).

## License

[Apache License 2.0](LICENSE)

# Gatelyst: a Java API gateway that reviews its own configuration

Gatelyst is an API gateway for Java and Spring Boot microservices, built on Spring Cloud Gateway. It handles
routing, JWT authentication, timeouts and access logs from one YAML file. The goal is a gateway that also checks
its own setup and tells you what is unsafe, with optional AI review using your own API key.

**Early development.** Routing, login checks, live reload, error handling and access logs work today.
Rate limits, metrics, the configuration checks and the AI review are not built yet.

## What works

- Routes requests to your services from one YAML file
- Checks JWTs against your login provider's public keys
- Refuses a route that does not say who may call it, or how long to wait
- Applies route changes without a restart, and keeps the old routes if the new file is wrong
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

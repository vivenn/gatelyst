# Gatelyst: a Java API gateway that reviews its own configuration

Gatelyst is an API gateway for Java and Spring Boot microservices, built on Spring Cloud Gateway. It handles
routing, JWT authentication, rate limiting, circuit breaking, timeouts and access logs from one YAML file. The goal
is a gateway that also checks its own setup and tells you what is unsafe, with optional AI review using your own API
key.

**Early development.** Everything under "What works" works today.

## What works

- Routes requests to your services from one YAML file
- Checks JWTs (RS256 and ES256) against your login provider's public keys. New keys work after five seconds at most,
  and withdrawn keys stop working within about five minutes
- Refuses a route that does not say who may call it, or how long to wait
- Checks your routes for ten unsafe settings, on your machine or in a build
- Asks an AI provider of your choice for more advice about your routes, if you want
- Applies route changes without a restart, and keeps the old routes if the new file is wrong
- Limits how often each user or address may call a route, also across several copies of the gateway with Redis
- Stops calling a service that is down, and tries it again after a pause
- Cuts off slow services, and answers every error in the same JSON format
- Writes one JSON log line per request, with a trace id, without making the request wait for it
- Turns that log into daily, weekly and monthly reports about usage, errors and speed
- Offers Prometheus metrics, OpenTelemetry traces, a Grafana dashboard and ready-made alerts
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

The image reads `/config/gatelyst.yml`. From the first release on, you can use `ghcr.io/vivenn/gatelyst:0.1.0` and
`ghcr.io/vivenn/gatelyst-cli:0.1.0` instead of building them.

On Kubernetes, use `/actuator/health/readiness` on port 9090 as the readiness check: it answers 200 only after the
gateway has warmed up.

Java is slow until it has compiled the busiest code. With 2 CPUs under full load, that takes about a minute. On
machines that small, set `gatelyst.warm-up` to `20s` or more.

## Check your routes

This command finds unsafe settings and says how to fix them. It sends nothing anywhere, unless you ask for the AI
review below:

```sh
java -jar cli/target/gatelyst-cli.jar check gatelyst.yml
```

```
HIGH   GL001  route "admin-api"
  /api/admin/** looks like an admin path, but anyone can open it
  Fix: auth: JWT
```

| Rule | Urgency | Finds |
|---|---|---|
| GL001 | high | An admin path that anyone can open |
| GL002 | high | A public route that matches every path |
| GL003 | high or medium | A route that is never used, because an earlier one takes its requests |
| GL004 | high or medium | A service outside your private network that is called without encryption |
| GL005 | high | An upstream that hands out the passwords of your cloud server |
| GL006 | high | A login path without a rate limit |
| GL007 | medium | Any other public route without a rate limit |
| GL008 | low | A timeout above 30 seconds |
| GL009 | low | A rate limit above 100 requests a second for one client |
| GL010 | low | An upstream on the same machine, which in a container is the gateway itself |

Without Java, use the image with the same commands. `/work` is the folder it reads from:

```sh
docker build -t gatelyst-cli --target cli .
docker run --rm -v "$PWD":/work gatelyst-cli check gatelyst.yml
docker logs <container> | docker run --rm -i --user "$(id -u)" -v "$PWD":/work gatelyst-cli report reports -
```

The exit code is 0 when all is well, 1 when something of high urgency was found, and 2 when the file could not be
checked, so it works in build scripts. Choose another level with `--fail-on=medium`, `low` or `never`.

The rules only know the routes file. They cannot tell whether a path that sounds harmless shows private data.

### In every pull request

Add this to `.github/workflows/gatelyst.yml` in the project that holds your routes file. A pull request with an unsafe
route then fails. This works from the first release on; until then, there is no published image.

```yaml
name: Gatelyst
on: pull_request
permissions:
  contents: read
jobs:
  routes:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: vivenn/gatelyst@v0.1.0
        with:
          file: gatelyst.yml
          fail-on: high
```

### Ask an AI as well

An AI can notice what fixed rules cannot, such as a public path whose name suggests private data. You bring your own
API key, and your provider bills you for each review:

```sh
export ANTHROPIC_API_KEY=...
java -jar cli/target/gatelyst-cli.jar check gatelyst.yml --ai=anthropic
```

| Option | Meaning |
|---|---|
| `--ai=anthropic` | Uses `ANTHROPIC_API_KEY`, and the model `claude-opus-5-6` unless you choose another |
| `--ai=openai` | Uses `OPENAI_API_KEY`. Needs `--ai-model` |
| `--ai-model=...` | The model to ask |
| `--ai-url=...` | Another service with the same request format, such as Bifrost or Ollama. If the key is set, it is sent there |

- **What is sent:** the settings of your routes, including the addresses of your services, and what the rules found.
  Route ids, comments in the file and your login settings are not sent. Without `--ai`, nothing is sent.
- **What it can do:** give advice. It cannot change your routes, hide what the rules found or change the exit code,
  even if someone hides instructions for the AI in a path.
- **What to expect:** advice can be wrong, or differ from one run to the next, so check a fix before you use it. If the
  AI does not answer, you still get the result of the rules.

**How good is it?** We test it on [30 made-up setups](cli/src/test/resources/ai-cases.yml) in which the fixed rules find
nothing. On 29 December 2026, `gemini-3.5-flash-lite` found all 21 problems and raised one false alarm. That was a
single run, and we had improved the instructions after seeing what the same setups showed us, so expect less on your
own routes. In one case it found the right problem but suggested a fix that would have opened a database tool to
everyone. The report now adds a warning when a fix sounds as if it could let more
people in, but it can miss one. Other models have not been measured.

## Rate limits

Add a limit to a route:

```yaml
rateLimit: {requests: 100, per: PT1M}   # 100 requests a minute
```

Logged-in users are counted by the subject of their token, everyone else by address. One IPv6 `/64` network
counts as one client. A client over the limit gets a 429 with a `Retry-After` header.

Each copy of the gateway counts for itself unless you set `gatelyst.redis-uri`. If Redis stops answering, each
copy goes back to counting for itself, so requests keep flowing.

## Monitoring

**Metrics.** Prometheus can read them at `http://localhost:9090/actuator/prometheus`. Besides the usual Java
metrics, there are:

| Metric | Meaning |
|---|---|
| `gatelyst_requests_seconds` | Number and duration of requests, by route, method and status |
| `gatelyst_circuit_breaker_opened_total` | How often the gateway stopped calling a failing service |
| `gatelyst_config_valid` | 0 when the new routes file was refused and the old routes are still in use |
| `gatelyst_redis_up` | 0 when Redis does not answer and rate limits are not shared |
| `gatelyst_login_keys_failures_total` | Failed attempts to fetch your login provider's keys |
| `gatelyst_log_lines_dropped_total` | Log lines lost because the log output was too slow or unreachable, for each `output` (`console` or `redis`) |

**Logs.** The gateway writes JSON lines to the console. A separate thread writes them, so a slow disk or log system does
not hold up requests. About 8,000 lines can wait in memory. After that, new lines are dropped and counted. Lines that
are still waiting are lost if the gateway crashes.

**Traces.** Every log line has a trace id. To send traces to an OpenTelemetry collector, set
`management.tracing.export.enabled=true` and
`management.opentelemetry.tracing.export.otlp.endpoint=http://collector:4318/v1/traces`. One in ten requests is
traced; change that with `management.tracing.sampling.probability`. Traces and logs leave out query strings and
login tokens.

**Dashboard and alerts.** [deploy/monitoring](deploy/monitoring) has a Grafana dashboard and Prometheus alerts. To
see everything on your own machine, create `gatelyst.yml` first and run the command below. If a route uses
`auth: JWT`, set `GATELYST_JWT_JWKS_URI`, `GATELYST_JWT_ISSUER` and `GATELYST_JWT_AUDIENCE` in your shell before.

```sh
docker compose -f deploy/monitoring/compose.yml up
```

Grafana is then at `http://localhost:3001` and Jaeger at `http://localhost:16686`.

## Daily, weekly and monthly reports

Turns the gateway's log into a web page: requests, failures, speed for each route, the busiest addresses, possible
attacks, and what changed since the time before. It is a separate program, so no part of it runs inside the gateway.

```sh
java -jar cli/target/gatelyst-cli.jar report reports gateway.log
docker logs <container> | java -jar cli/target/gatelyst-cli.jar report reports -
java -jar cli/target/gatelyst-cli.jar report reports --period=week
```

The folder `reports` keeps one small file for each day, so you can delete the log and still create reports. `--period`
is `day`, `week` (7 days) or `month` (30 days). The report ends on the newest day, or on the one you choose with
`--day=2026-12-28`. Days start at midnight in your time zone, or in the one you name with `--zone=Europe/Berlin`.

- **Several logs for one day:** name them all in one command. Separate runs are not added together: the one with the
  most requests is kept.
- **Privacy:** the files contain client addresses, so only your user can read them. Delete old ones yourself.
- **Busiest addresses:** the daily files keep the 100 busiest of each day, so an address that is quiet on most days can
  have a number that is too low in a weekly or monthly report.
- **What counts as failed:** answers with a status of 500 or above. Refused requests, such as a missing login, have
  their own table.

### Several gateways, one report

If you run several copies of the gateway, let them store the request log in one Redis. The console log stays as it is.

```sh
export GATELYST_LOG_REDIS_URI=redis://redis:6379       # for each gateway, and for the report
java -jar cli/target/gatelyst-cli.jar report reports redis
```

- **Requests never wait for Redis.** While it is unreachable, about 8,000 lines wait in the memory of each gateway. After
  that, new ones are dropped and counted. If a gateway crashes, the lines it had not sent yet are lost.
- **Set the size for a full day.** Redis keeps the newest 250,000 requests of all gateways together, and older ones make
  room. Raise `gatelyst.log-redis-max-lines` if you have more in a day. The report says how far back Redis goes.
- **Redis needs the memory.** If the same Redis shares your rate limits and runs out of memory, those are affected too.
  Redis also loses the log when it restarts, unless you let it save to disk.
- **Privacy:** the log contains client addresses. Protect Redis with a password and use `rediss://` outside your private
  network. To delete the log, run `redis-cli DEL gatelyst:requests`.

### Possible attacks

The report looks for five patterns and says how sure it is. It always names a harmless reason too, and it never blocks
anyone.

| Pattern | Worth a look | Very likely |
|---|---|---|
| Password guessing from one address | 20 refused logins in a day, and over three times as many as successful ones | 100 in one hour, and over ten times as many |
| Password guessing from many addresses | 200 refused logins from 50 addresses, and over three times as many as successful ones | |
| Search for weak spots | 30 different paths that do not exist | 3 paths that only such searches use, such as `/.env` and `/wp-login.php` |
| A private file open to everyone | A successful answer for a path such as `/.env` or `/.git/` | |
| Kept going over the rate limit | 1,000 requests over the limit in a day | |

- **Someone forgot a password:** a few refused logins are not reported, and neither is an office where most logins work.
- **What it cannot see:** user names, because they are not in the log. Slow guessing stays below the limits, and so does
  an attacker who also logs in successfully many times.
- **What counts as a login:** a `POST` to a path that ends in `login`, `signin`, `sign-in`, `logon`, `authenticate`,
  `otp` or `mfa`.
- **How good are the limits?** We chose them by judgement and tested them with made-up traffic, not with real attacks.

### Let an AI explain the report

With your own API key, an AI writes a short summary and possible improvements at the top of the page:

```sh
export ANTHROPIC_API_KEY=...
java -jar cli/target/gatelyst-cli.jar report reports gateway.log --period=week --ai=anthropic
```

The options are the same as for [your routes](#ask-an-ai-as-well).

- **What is sent:** one request with the calculated numbers. Addresses and route names are replaced by "client 1" and
  "route 1", and the log itself is never sent.
- **What the AI does not decide:** it calculates nothing and does not judge attacks. The numbers and the security part
  come from fixed rules.
- **Made-up numbers:** the page points out every number that the AI was not given. It cannot notice a real number in the
  wrong place, so compare with the tables. The suggested improvements are not checked, because they can contain new
  values.
- **If the AI does not answer,** you still get the report without the summary.

**How good is it?** On 29 December 2026 we gave `gemini-3.5-flash-lite` four made-up situations, twice each. It described
the failing service and the password guessing both times, raised no false alarm about a quiet day or forgotten passwords,
and made up no numbers. It missed a slower service in one of two answers. We had improved the instructions on the same
situations, so expect less on your own traffic. Other models have not been measured.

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
| `gatelyst.log-redis-uri` | none | Redis that also stores the request log, for [reports](#several-gateways-one-report) |
| `gatelyst.log-redis-max-lines` | `250000` | How many requests Redis keeps. A million need about 430 MB, or 1.1 GB if clients send very long paths |
| `gatelyst.circuit-breaker-pause` | `10s` | How long to leave a failing service alone |
| `gatelyst.warm-up` | `5s` | How long to practise before reporting ready. `0s` turns it off |

When you replace the routes file, write a new file and rename it into place, so the gateway never reads a
half-written one.

## Project layout

- `core`: the configuration format and the review rules, with no web framework
- `gateway`: the gateway itself, built on Spring Cloud Gateway
- `cli`: the `check` command

## Contributing

Contributions are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md). Report security problems privately, as
described in [SECURITY.md](SECURITY.md).

## License

Use Gatelyst under the [Apache License 2.0](LICENSE) or the [MIT License](LICENSE-MIT), whichever you prefer.

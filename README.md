<div align="center">

<img src="docs/images/logo.svg" width="96" alt="Gatelyst logo: a heartbeat line passing between two gate posts">

# Gatelyst

**The Java API gateway that reviews its own setup**

Routing, login checks, rate limits and monitoring for your microservices, from one YAML file.<br>
It also finds unsafe settings and writes reports about your traffic, with AI if you want.

[![Build](https://github.com/vivenn/gatelyst/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/vivenn/gatelyst/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-2563eb)](LICENSE)
![Java 25](https://img.shields.io/badge/Java-25-2563eb)
![Spring Boot 4.2](https://img.shields.io/badge/Spring_Boot-4.2-0d9488)
[![Contributions welcome](https://img.shields.io/badge/contributions-welcome-0d9488)](CONTRIBUTING.md)

[Quick start](#quick-start) · [Features](#features) · [Reports](#reports-you-can-read) · [Documentation](#documentation) · [Contributing](#contributing)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/report-dark.png">
  <img src="docs/images/report-light.png" width="800" alt="A weekly report: 15,600 requests, 98.22% answered without failure, a chart of requests per day, and a chart of failed requests with a peak on Thursday">
</picture>

<sub>A weekly report, made from example traffic</sub>

</div>

> [!NOTE]
> Gatelyst is in early development, and settings may still change. Everything here works today, except the ready-made
> pull request check, which starts with the first release.

## Why Gatelyst?

Many gateway problems start in the settings: an admin path that anyone can open, a login without a rate limit, a
route that never gets a request. Gatelyst looks for them before they go live, and afterwards it tells you in plain words
how your services are doing.

```
HIGH   GL001  route "admin-api"
  /api/admin/** looks like an admin path, but anyone can open it
  Fix: auth: JWT
```

## Features

| Feature | What it does |
|---|---|
| 🔐 **Secure by default** | Checks JWTs (RS256 and ES256). Refuses a route that does not say who may call it. Drops faked client addresses and blocks paths like `/public/../private` |
| 🔎 **Reviews its own setup** | [Ten rules](docs/check.md) find unsafe settings, on your machine or in every pull request |
| 📊 **Reports** | [Daily, weekly and monthly pages](docs/reports.md) about usage, errors, speed and possible attacks |
| 🤖 **AI if you want it** | Explains reports and gives advice about your routes, with your own API key. Without it, nothing is sent |
| 🚦 **Rate limits** | For each user or address, and shared between several gateways with Redis |
| 🛟 **Handles failing services** | Cuts off slow ones, stops calling broken ones, and tries them again after a pause |
| 🔄 **Changes without a restart** | Picks up a new routes file by itself, and keeps the old routes if the new file is wrong |
| 📈 **Easy to watch** | [Prometheus metrics, OpenTelemetry traces, JSON logs](docs/monitoring.md), a Grafana dashboard and ready-made alerts |
| ⚡ **Never blocks** | Requests do not wait for logs, reports or AI. Built on Spring Cloud Gateway and Netty |

## Quick start

You need Java 25 and Maven. No Java? [Use Docker](docs/running.md#in-docker).

**1. Build it**

```sh
git clone https://github.com/vivenn/gatelyst.git
cd gatelyst
mvn package
```

**2. Describe a route.** Save this as `gatelyst.yml`:

```yaml
routes:
  - id: github
    path: /repos/**
    upstream: https://api.github.com
    auth: PUBLIC                          # or JWT, to require a login
    timeout: PT5S                         # 5 seconds
    rateLimit: {requests: 5, per: PT1M}   # 5 requests a minute for each client
```

**3. Start the gateway**

```sh
java -jar gateway/target/gatelyst.jar
```

**4. Call it from another terminal**

```sh
curl http://localhost:8080/repos/vivenn/gatelyst
```

The answer comes from GitHub, through your gateway. Call it six times within a minute, and the last answer is
`{"status":429,"title":"Too Many Requests"}`.

**5. Let it review your setup.** Remove the `rateLimit` line and run:

```sh
java -jar cli/target/gatelyst-cli.jar check gatelyst.yml
```

```
MEDIUM GL007  route "github"
  anyone can call /repos/** as often as they like
  Fix: add a limit that fits, for example rateLimit: {requests: 100, per: PT1M}
```

Next: [require a login, run it in Docker and see all settings](docs/running.md).

## How it works

```mermaid
flowchart LR
    users[Your users] --> gateway[Gatelyst gateway] --> services[Your services]
    check["check command<br>finds unsafe settings"] -.-> routes[gatelyst.yml] --> gateway
    gateway -.-> monitoring[Prometheus, Grafana, OpenTelemetry]
    gateway -.-> log[Request log] -.-> report["report command<br>writes your reports"]
```

`check` and `report` are a separate program. No AI and no report ever runs inside the gateway, so they cannot slow down
or stop your requests.

## Reports you can read

The gateway writes its request log to the console. Save that output as `gateway.log`, and turn it into a page:

```sh
java -jar cli/target/gatelyst-cli.jar report reports gateway.log --period=week
```

You get one web page with requests, failures, the speed of each route, what changed since last week, and possible
attacks. The report says how sure it is about an attack and always names a harmless reason too, because someone may
simply have forgotten a password.

Add `--ai=anthropic` or `--ai=openai`, and an AI writes a short summary at the top. It only gets the calculated numbers,
with addresses and route names replaced, never the log itself. [More about reports](docs/reports.md)

## Documentation

| Page | What you find there |
|---|---|
| [Run the gateway](docs/running.md) | Login checks, Docker, Kubernetes, rate limits and all settings |
| [Check your routes](docs/check.md) | The ten rules, the pull request check, and AI advice |
| [Reports](docs/reports.md) | Daily, weekly and monthly reports, several gateways, and how attacks are recognised |
| [Monitoring](docs/monitoring.md) | Metrics, logs, traces, dashboard and alerts |

## Project layout

- `core`: the configuration format and the review rules, with no web framework
- `gateway`: the gateway itself, built on Spring Cloud Gateway
- `cli`: the `check` and `report` commands

## Contributing

Contributions are welcome, and so are questions and ideas. Start with [CONTRIBUTING.md](CONTRIBUTING.md), or
[open an issue](https://github.com/vivenn/gatelyst/issues). Please report security problems privately, as described in
[SECURITY.md](SECURITY.md).

If Gatelyst helps you, a ⭐ helps others find it.

## License

[MIT License](LICENSE)

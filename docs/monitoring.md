# Monitoring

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

**Dashboard and alerts.** [deploy/monitoring](../deploy/monitoring) has a Grafana dashboard and Prometheus alerts. To
see everything on your own machine, create `gatelyst.yml` first and run the command below. If a route uses
`auth: JWT`, set `GATELYST_JWT_JWKS_URI`, `GATELYST_JWT_ISSUER` and `GATELYST_JWT_AUDIENCE` in your shell before.

```sh
docker compose -f deploy/monitoring/compose.yml up
```

Grafana is then at `http://localhost:3001` and Jaeger at `http://localhost:16686`.

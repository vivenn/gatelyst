package dev.gatelyst.gateway.observability;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import dev.gatelyst.core.log.RequestLog;
import dev.gatelyst.gateway.config.GatelystProperties;
import io.lettuce.core.RedisURI;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.stereotype.Component;

/** Also stores the request log in Redis, so that one report can cover several copies of the gateway. */
@Component
@ConditionalOnProperty("gatelyst.log-redis-uri")
class RedisLogOutput implements MeterBinder, DisposableBean {

  private final Logger requests = (Logger) LoggerFactory.getLogger(RequestLog.LOGGER);
  private final RedisLog redis;
  private final NonBlockingLog queue = new NonBlockingLog();

  RedisLogOutput(GatelystProperties properties) {
    LoggerContext context = requests.getLoggerContext();
    StructuredLogEncoder encoder = new StructuredLogEncoder();
    encoder.setContext(context);
    encoder.setFormat("ecs");
    encoder.start();
    redis = new RedisLog(RedisURI.create(properties.logRedisUri()), properties.logRedisMaxLines(), encoder);
    redis.setContext(context);
    redis.start();
    queue.setName("REDIS");
    queue.setContext(context);
    queue.setMaxFlushTime(RedisLog.STOP_MILLIS + 1_000);
    queue.addAppender(redis);
    queue.start();
    requests.addAppender(queue);
  }

  @Override
  public void bindTo(MeterRegistry registry) {
    FunctionCounter.builder(LogMetrics.DROPPED, this, output -> output.queue.droppedLines() + output.redis.lostLines())
        .description(LogMetrics.DROPPED_DESCRIPTION)
        .tag(LogMetrics.OUTPUT, "redis")
        .register(registry);
  }

  /** Stopping the queue sends what is left and then stops the Redis log. */
  @Override
  public void destroy() {
    requests.detachAppender(queue);
    queue.stop();
  }
}

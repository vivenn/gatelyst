package dev.gatelyst.gateway.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import dev.gatelyst.core.log.RequestLog;
import io.lettuce.core.Range;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.api.sync.RedisCommands;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.LoggerFactory;

class RedisLogTest {

  private final Logger logger = (Logger) LoggerFactory.getLogger("test");

  @Test
  @Timeout(10)
  void anUnreachableRedisHoldsUpNobody() {
    NonBlockingLog queue = queue(RedisURI.create("redis://127.0.0.1:1"), 100);

    for (int i = 0; i < 20_000; i++) {
      queue.doAppend(line("line " + i));
    }

    assertThat(queue.droppedLines()).isGreaterThan(10_000);
    queue.stop();
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "GATELYST_TEST_REDIS", matches = "redis.*")
  void storesEveryLineInOrder() {
    withRedis(redis -> {
      NonBlockingLog queue = queue(redisUri(), 1_000_000);

      for (int i = 0; i < 5_000; i++) {
        queue.doAppend(line("line " + i));
      }
      queue.stop();

      List<String> stored = redis.xrange(RequestLog.REDIS_STREAM, Range.unbounded()).stream()
          .map(message -> message.getBody().get(RequestLog.REDIS_FIELD)).toList();
      assertThat(stored).hasSize(5_000).startsWith("line 0", "line 1").endsWith("line 4999");
      assertThat(queue.droppedLines()).isZero();
    });
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "GATELYST_TEST_REDIS", matches = "redis.*")
  void theLogCannotFillRedis() {
    withRedis(redis -> {
      NonBlockingLog queue = queue(redisUri(), 1_000);

      for (int i = 0; i < 5_000; i++) {
        queue.doAppend(line("line " + i));
      }
      queue.stop();

      assertThat(redis.xlen(RequestLog.REDIS_STREAM)).isBetween(1_000L, 1_200L);
    });
  }

  @Test
  @EnabledIfEnvironmentVariable(named = "GATELYST_TEST_REDIS", matches = "redis.*")
  void countsWhatRedisRefuses() {
    withRedis(redis -> {
      redis.set(RequestLog.REDIS_STREAM, "not a stream");
      PatternLayoutEncoder encoder = encoder();
      RedisLog log = new RedisLog(redisUri(), 100, encoder);
      log.start();

      log.doAppend(line("refused"));

      await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> assertThat(log.lostLines()).isEqualTo(1));
      log.stop();
    });
  }

  private interface RedisTest {
    void run(RedisCommands<String, String> redis);
  }

  private static void withRedis(RedisTest test) {
    RedisClient client = RedisClient.create(redisUri());
    try (var connection = client.connect()) {
      connection.sync().del(RequestLog.REDIS_STREAM);
      test.run(connection.sync());
      connection.sync().del(RequestLog.REDIS_STREAM);
    } finally {
      client.shutdown();
    }
  }

  private static RedisURI redisUri() {
    return RedisURI.create(System.getenv("GATELYST_TEST_REDIS"));
  }

  private NonBlockingLog queue(RedisURI uri, long maxLines) {
    RedisLog redis = new RedisLog(uri, maxLines, encoder());
    redis.setContext(logger.getLoggerContext());
    redis.start();
    NonBlockingLog queue = new NonBlockingLog();
    queue.setContext(logger.getLoggerContext());
    queue.setMaxFlushTime(RedisLog.STOP_MILLIS + 1_000);
    queue.addAppender(redis);
    queue.start();
    return queue;
  }

  private PatternLayoutEncoder encoder() {
    LoggerContext context = logger.getLoggerContext();
    PatternLayoutEncoder encoder = new PatternLayoutEncoder();
    encoder.setContext(context);
    encoder.setPattern("%msg%n");
    encoder.start();
    return encoder;
  }

  private ILoggingEvent line(String text) {
    return new LoggingEvent("test", logger, Level.INFO, text, null, null);
  }
}

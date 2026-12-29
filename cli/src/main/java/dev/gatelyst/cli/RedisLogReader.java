package dev.gatelyst.cli;

import dev.gatelyst.core.log.RequestLog;
import io.lettuce.core.Limit;
import io.lettuce.core.Range;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.StreamMessage;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.sync.RedisCommands;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Reads the request log that gateways stored in Redis. */
final class RedisLogReader {

  /** Small steps, because Redis answers nobody else while it collects a step. */
  private static final int LINES_PER_STEP = 1_000;
  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  /** Kept in a field, because Java forgets the level of a logger that nobody holds. */
  private static final Logger NETWORK_LOG = Logger.getLogger("io.netty");

  static {
    NETWORK_LOG.setLevel(Level.SEVERE);
  }

  private RedisLogReader() {}

  /**
   * Leaves the log in Redis.
   *
   * @return the time of the oldest line, or empty when there is none
   */
  static Optional<Instant> read(String uri, Consumer<String> lines) throws IOException {
    RedisClient client = null;
    try {
      RedisURI address = RedisURI.create(uri);
      address.setTimeout(TIMEOUT);
      client = RedisClient.create(address);
      try (StatefulRedisConnection<String, String> connection = client.connect()) {
        return read(connection.sync(), lines);
      }
    } catch (IllegalArgumentException e) {
      throw new UsageException("The address of Redis must look like redis://host:6379");
    } catch (RedisException e) {
      throw new IOException("Redis did not answer", e);
    } finally {
      if (client != null) {
        client.shutdown(0, 1, TimeUnit.SECONDS);
      }
    }
  }

  private static Optional<Instant> read(RedisCommands<String, String> redis, Consumer<String> lines) {
    String stream = RequestLog.REDIS_STREAM;
    List<StreamMessage<String, String>> newest = redis.xrevrange(stream, Range.unbounded(), Limit.from(1));
    if (newest.isEmpty()) {
      return Optional.empty();
    }
    // Lines that arrive from now on are for the next report.
    Range.Boundary<String> end = Range.Boundary.including(newest.getFirst().getId());
    List<StreamMessage<String, String>> step =
        redis.xrange(stream, Range.from(Range.Boundary.unbounded(), end), Limit.from(LINES_PER_STEP));
    Optional<Instant> oldest = step.stream().findFirst().map(RedisLogReader::time);
    while (!step.isEmpty()) {
      step.forEach(message -> lines.accept(message.getBody().getOrDefault(RequestLog.REDIS_FIELD, "")));
      step = redis.xrange(stream, Range.from(Range.Boundary.excluding(step.getLast().getId()), end),
          Limit.from(LINES_PER_STEP));
    }
    return oldest;
  }

  /** Redis names each line after the time it arrived. */
  private static Instant time(StreamMessage<String, String> message) {
    return Instant.ofEpochMilli(Long.parseLong(message.getId().split("-")[0]));
  }
}

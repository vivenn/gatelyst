package dev.gatelyst.gateway.observability;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.UnsynchronizedAppenderBase;
import ch.qos.logback.core.encoder.Encoder;
import dev.gatelyst.core.log.RequestLog;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.RedisURI;
import io.lettuce.core.XAddArgs;
import io.lettuce.core.api.StatefulRedisConnection;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.LongAdder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Sends log lines to a Redis stream. It waits while Redis is unreachable, so it must run behind a
 * {@link NonBlockingLog}. The Redis client sends unanswered lines again after a lost connection, so a line can rarely
 * arrive twice.
 */
final class RedisLog extends UnsynchronizedAppenderBase<ILoggingEvent> {

  private static final Logger LOG = LoggerFactory.getLogger(RedisLog.class);
  /** Limits memory use while Redis is slow. */
  private static final int MAX_UNANSWERED = 1_000;
  /** Sending lines in groups takes much less processor time than sending each one. */
  private static final int SEND_AFTER_LINES = 100;
  private static final long SEND_AFTER_MILLIS = 100;
  private static final long RECONNECT_MILLIS = 1_000;
  static final int STOP_MILLIS = 2_000;

  private final RedisClient client;
  private final long maxLines;
  private final Encoder<ILoggingEvent> encoder;
  private final Semaphore unanswered = new Semaphore(MAX_UNANSWERED);
  private final LongAdder lostLines = new LongAdder();
  private final AtomicBoolean failing = new AtomicBoolean();
  private StatefulRedisConnection<String, String> connection;
  private int unsent;
  /** Null until the gateway stops. */
  private Long stopAt;

  RedisLog(RedisURI uri, long maxLines, Encoder<ILoggingEvent> encoder) {
    this.client = RedisClient.create(uri);
    this.maxLines = maxLines;
    this.encoder = encoder;
  }

  @Override
  protected void append(ILoggingEvent event) {
    String line = new String(encoder.encode(event), StandardCharsets.UTF_8).strip();
    if (!connect() || !waitForRoom()) {
      lostLines.increment();
      return;
    }
    XAddArgs limit = XAddArgs.Builder.maxlen(maxLines).approximateTrimming();
    connection.async().xadd(RequestLog.REDIS_STREAM, limit, RequestLog.REDIS_FIELD, line)
        .whenComplete((id, error) -> answered(error));
    if (++unsent >= SEND_AFTER_LINES) {
      unsent = 0;
      connection.flushCommands();
    }
  }

  private void answered(Throwable error) {
    unanswered.release();
    if (error != null) {
      lostLines.increment();
      reportFailure(error);
    } else if (failing.compareAndSet(true, false)) {
      LOG.info("Redis stores the request log again");
    }
  }

  private boolean connect() {
    while (connection == null && timeLeft() > 0) {
      try {
        connection = client.connect();
        connection.setAutoFlushCommands(false);
        client.getResources().eventExecutorGroup().scheduleAtFixedRate(connection::flushCommands, SEND_AFTER_MILLIS,
            SEND_AFTER_MILLIS, TimeUnit.MILLISECONDS);
      } catch (RedisException e) {
        if (Thread.interrupted()) {
          stopSoon();
        } else {
          reportFailure(e);
          pause();
        }
      }
    }
    return connection != null;
  }

  private void pause() {
    try {
      Thread.sleep(Math.min(RECONNECT_MILLIS, timeLeft()));
    } catch (InterruptedException e) {
      stopSoon();
    }
  }

  private boolean waitForRoom() {
    while (true) {
      try {
        return unanswered.tryAcquire(timeLeft(), TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
        stopSoon();
      }
    }
  }

  /** The queue interrupts its thread when the gateway stops. The lines that are left still get a moment. */
  private void stopSoon() {
    if (stopAt == null) {
      stopAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_MILLIS);
    }
  }

  private long timeLeft() {
    return stopAt == null ? Long.MAX_VALUE : Math.max(0, TimeUnit.NANOSECONDS.toMillis(stopAt - System.nanoTime()));
  }

  /** Once, and not for every line. */
  private void reportFailure(Throwable error) {
    if (failing.compareAndSet(false, true)) {
      LOG.warn("Redis does not store the request log: {}", error.toString());
    }
  }

  long lostLines() {
    return lostLines.sum();
  }

  @Override
  public void stop() {
    super.stop();
    if (connection != null) {
      connection.flushCommands();
    }
    try {
      unanswered.tryAcquire(MAX_UNANSWERED, 1, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    client.shutdown(0, 1, TimeUnit.SECONDS);
  }
}
